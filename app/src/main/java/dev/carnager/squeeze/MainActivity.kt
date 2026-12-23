package dev.carnager.squeeze

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model by viewModels<ShareModel>()
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) model.start(it)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val shared = intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE
        if (shared) model.receive(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                snapshotFlow { model.screen }.collect { state ->
                    if (state is Screen.Ready && state.automatic) forward(state)
                }
            }
        }
        setContent {
            val state = model.screen
            val dark = isSystemInDarkTheme()
            val colors = if (dark) darkColorScheme(primary = Color(0xFFCBFA84), onPrimary = Color(0xFF173723),
                background = Color(0xFF101A17), surface = Color(0xFF1E3029))
            else lightColorScheme(primary = Color(0xFF165345), background = Color(0xFFF3F6EE), surface = Color.White)
            val exit: () -> Unit = {
                model.cancel()
                if (shared) finish()
            }
            BackHandler(state != Screen.Home) { exit() }
            DisposableEffect(state is Screen.Running) {
                if (state is Screen.Running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize(), color = colors.background) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())
                        .padding(24.dp).widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.drawable.squeeze), null, Modifier.size(48.dp))
                            Spacer(Modifier.width(14.dp))
                            Text("Squeeze", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                        }
                        when (state) {
                            Screen.Home -> {
                                Text("Share photos or videos to Squeeze from any app. After compression, choose where to send them.",
                                    style = MaterialTheme.typography.bodyLarge)
                                Presets(model.preset, model::select)
                                Button({ picker.launch(arrayOf("image/*", "video/*")) }, Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                                    Text("Choose photos or videos")
                                }
                                Text("Processed on this device. Originals stay untouched. Photos become JPEGs with a white background. Videos become MP4s.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            is Screen.Running -> {
                                Text("Compressing ${state.index} of ${state.count}", style = MaterialTheme.typography.headlineSmall)
                                if (state.percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                                else LinearProgressIndicator({ state.percent / 100f }, Modifier.fillMaxWidth())
                                Text(model.preset.label + (state.percent?.let { " · $it%" } ?: ""))
                                OutlinedButton({ exit() }) { Text("Cancel") }
                            }
                            is Screen.Ready -> {
                                Summary(state.results)
                                Button({ forward(state) }, Modifier.fillMaxWidth()) { Text("Share") }
                                TextButton({ exit() }) { Text("Done") }
                            }
                            is Screen.Failure -> {
                                Text(state.message)
                                Button({ exit() }) { Text("Go back") }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun forward(state: Screen.Ready) {
        model.screen = state.copy(automatic = false)
        startActivity(shareIntent(state.results))
    }
}

@Composable
private fun Presets(current: Preset, select: (Preset) -> Unit) {
    Text("Compression", style = MaterialTheme.typography.titleMedium)
    Surface(shape = RoundedCornerShape(24.dp)) {
        Column {
            Preset.entries.forEach { preset ->
                val selected = preset == current
                Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { select(preset) }
                    .padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.label, fontWeight = FontWeight.SemiBold)
                        Text("Photo ${preset.pixels} px  ·  Video ${preset.videoEdge} px",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    RadioButton(selected, onClick = null)
                }
            }
        }
    }
}

@Composable
private fun Summary(results: List<Output>) {
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    Text("Ready to share", style = MaterialTheme.typography.headlineSmall)
    val before = results.mapNotNull { it.originalSize }
    val after = size(results.sumOf { it.file.length() })
    Text(if (before.size == results.size) "${size(before.sum())} → $after" else after)
    if (results.any { it.originalSize != null && it.file.length() >= it.originalSize }) {
        Text("At least one file didn’t get smaller. Share the converted files anyway?")
    }
}
