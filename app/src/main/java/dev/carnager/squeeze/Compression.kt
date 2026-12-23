package dev.carnager.squeeze

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

enum class Preset(val label: String, val pixels: Int, val quality: Int, val videoEdge: Int, val bitrate: Int) {
    Compact("Compact", 1280, 70, 854, 900_000),
    Balanced("Balanced", 2048, 82, 1280, 2_500_000),
    Detailed("High quality", 3072, 91, 1920, 5_000_000)
}

data class Output(val file: File, val mime: String, val originalSize: Long?)

suspend fun Context.compress(
    uri: Uri,
    folder: File,
    index: Int,
    preset: Preset,
    declaredType: String? = null,
    progress: (Int) -> Unit
): Output {
    require(uri.scheme == "content" && uri.authority != "$packageName.files") {
        "Choose a photo or video from a media app."
    }
    val (type, size) = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getLong(0).takeIf { n -> n > 0 } else null
            }
        }.getOrNull()
        val resolved = contentResolver.getType(uri)
        val mediaType = resolved?.takeIf { it.startsWith("image/") || it.startsWith("video/") }
        (mediaType ?: declaredType.orEmpty()) to bytes
    }
    val name = "Squeeze-${folder.name.take(8)}-$index"
    return when {
        type.startsWith("image/") -> {
            val file = File(folder, "$name.jpg")
            withContext(Dispatchers.IO) { encodePhoto(uri, file, preset) }
            Output(file, "image/jpeg", size)
        }
        type.startsWith("video/") -> {
            val file = File(folder, "$name.mp4")
            encodeVideo(uri, file, preset, progress)
            Output(file, "video/mp4", size)
        }
        else -> throw IllegalArgumentException("This file is not a supported image or video.")
    }
}

private fun Context.encodePhoto(uri: Uri, file: File, preset: Preset) {
    val source = ImageDecoder.createSource(contentResolver, uri)
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        require(!info.isAnimated) { "Animated images aren’t supported." }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = true
        val w = info.size.width
        val h = info.size.height
        val ratio = preset.pixels.toDouble() / maxOf(w, h)
        if (ratio < 1) decoder.setTargetSize(
            (w * ratio).roundToInt().coerceAtLeast(1),
            (h * ratio).roundToInt().coerceAtLeast(1)
        )
    }
    try {
        if (bitmap.hasAlpha()) Canvas(bitmap).drawColor(Color.WHITE, android.graphics.PorterDuff.Mode.DST_OVER)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, preset.quality, it)) }
    } finally {
        bitmap.recycle()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private suspend fun Context.encodeVideo(uri: Uri, file: File, preset: Preset, progress: (Int) -> Unit) {
    val effects = withContext(Dispatchers.IO) {
        val metadata = MediaMetadataRetriever()
        try {
            metadata.setDataSource(this@encodeVideo, uri)
            val width = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
            val height = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
            val rotation = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
            val longest = maxOf(width, height)
            if (longest <= preset.videoEdge) emptyList() else {
                val displayHeight = if (rotation % 180 == 0) height else width
                val target = (displayHeight.toLong() * preset.videoEdge / longest).toInt()
                listOf(Presentation.createForHeight(target.coerceAtLeast(2) / 2 * 2))
            }
        } finally {
            metadata.release()
        }
    }
    val encoder = DefaultEncoderFactory.Builder(this)
        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(preset.bitrate).build())
        .build()
    val item = EditedMediaItem.Builder(MediaItem.fromUri(uri))
        .setEffects(Effects(emptyList(), effects)).build()
    coroutineScope {
        val transformer = Transformer.Builder(this@encodeVideo)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoder).build()
        val updates = launch {
            val holder = ProgressHolder()
            while (isActive) {
                delay(250)
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress)
            }
        }
        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                transformer.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        continuation.resume(Unit)
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        continuation.resumeWithException(exportException)
                    }
                })
                transformer.start(item, file.absolutePath)
            }
        } finally {
            updates.cancel()
            transformer.cancel()
        }
    }
}
