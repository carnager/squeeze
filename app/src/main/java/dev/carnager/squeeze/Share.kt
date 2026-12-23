package dev.carnager.squeeze

import android.app.Application
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.*
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

fun Intent.incoming(): List<Uri> {
    val streams = when (action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> return emptyList()
    }
    return streams.filterIsInstance<Uri>().ifEmpty {
        clipData?.let { clip -> List(clip.itemCount) { clip.getItemAt(it).uri }.filterNotNull() }.orEmpty()
    }.distinct()
}

fun Context.shareIntent(outputs: List<Output>): Intent {
    val uris = ArrayList(outputs.map { FileProvider.getUriForFile(this, "$packageName.files", it.file) })
    val send = Intent().apply {
        type = outputs.map { it.mime }.distinct().singleOrNull() ?: "*/*"
        if (uris.size == 1) {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            action = Intent.ACTION_SEND_MULTIPLE
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        clipData = ClipData.newUri(contentResolver, "Squeeze", uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(send, null).putExtra(
        Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, MainActivity::class.java))
    )
}

sealed interface Screen {
    data object Home : Screen
    data class Running(val index: Int, val count: Int, val percent: Int? = null) : Screen
    data class Ready(val results: List<Output>, val automatic: Boolean) : Screen
    data class Failure(val message: String) : Screen
}

class ShareModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var preset by mutableStateOf(Preset.entries.firstOrNull { it.name == prefs.getString("preset", null) } ?: Preset.Balanced)
        private set
    var screen by mutableStateOf<Screen>(Screen.Home)
    private var work: Job? = null
    private val root = File(app.cacheDir, "shared")

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - 86_400_000
            root.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
        }
    }

    fun select(value: Preset) {
        preset = value
        prefs.edit().putString("preset", value.name).apply()
    }

    fun cancel() {
        work?.cancel()
        screen = Screen.Home
    }

    private var received = false

    fun receive(intent: Intent) {
        if (received) return
        received = true
        start(intent.incoming(), intent.type)
    }

    fun start(uris: List<Uri>, declaredType: String? = null) {
        cancel()
        if (uris.isEmpty()) {
            screen = Screen.Failure("No photos or videos were attached.")
            return
        }
        val selected = preset
        work = viewModelScope.launch {
            val folder = File(root, UUID.randomUUID().toString())
            var complete = false
            try {
                screen = Screen.Running(1, uris.size)
                withContext(Dispatchers.IO) { check(folder.mkdirs()) }
                val results = uris.mapIndexed { i, uri ->
                    val step = Screen.Running(i + 1, uris.size)
                    screen = step
                    app.compress(uri, folder, i + 1, selected, declaredType) { screen = step.copy(percent = it) }
                }
                val smaller = results.none { it.originalSize != null && it.file.length() >= it.originalSize }
                screen = Screen.Ready(results, smaller)
                complete = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                android.util.Log.w("Squeeze", "Compression failed", e)
                screen = Screen.Failure(when (e) {
                    is IllegalArgumentException -> e.message ?: "Unsupported media."
                    is SecurityException -> "Access expired. Choose the file again."
                    else -> "Couldn’t compress this file. Check the format and available storage."
                })
            } finally {
                if (!complete) withContext(NonCancellable + Dispatchers.IO) { folder.deleteRecursively() }
            }
        }
    }
}
