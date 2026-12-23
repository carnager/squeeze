package dev.carnager.squeeze

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ShareTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun clipOnlyAndDuplicateStreams() {
        val a = Uri.parse("content://example/a")
        val b = Uri.parse("content://example/b")
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            clipData = ClipData.newRawUri("image", a).apply { addItem(ClipData.Item(b)) }
        }
        assertEquals(listOf(a, b), send.incoming())
        send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(b, a, b))
        assertEquals(listOf(b, a), send.incoming())
    }

    @Test fun mixedBatchGrantsReadAccessInOrder() {
        val root = File(context.cacheDir, "shared")
        val items = listOf(Output(File(root, "first.jpg"), "image/jpeg", null),
            Output(File(root, "second.mp4"), "video/mp4", null))
        val send = context.shareIntent(items).target()
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        assertEquals("*/*", send.type)
        assertEquals(2, send.clipData!!.itemCount)
        assertEquals(send.incoming(), List(2) { send.clipData!!.getItemAt(it).uri })
        assertEquals(listOf("first.jpg", "second.mp4"), send.incoming().map { it.lastPathSegment })
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    fun photoKeepsAspectAndFlattensAlpha() = runBlocking {
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Squeeze-test.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        })!!
        val folder = File(context.cacheDir, "shared/test").apply { mkdirs() }
        try {
            resolver.openOutputStream(uri)!!.use {
                Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            val result = context.compress(uri, folder, 1, Preset.Compact) {}
            val send = context.shareIntent(listOf(result)).target()
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals("image/jpeg", send.type)
            val photo = resolver.openInputStream(send.incoming().single())!!.use { BitmapFactory.decodeStream(it)!! }
            assertEquals(1280, photo.width)
            assertEquals(640, photo.height)
            assertEquals(Color.WHITE, photo.getPixel(0, 0))
        } finally {
            resolver.delete(uri, null, null)
            folder.deleteRecursively()
        }
    }

    private fun Intent.target() = IntentCompat.getParcelableExtra(this, Intent.EXTRA_INTENT, Intent::class.java)!!
}
