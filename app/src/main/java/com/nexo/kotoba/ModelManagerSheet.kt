package com.nexo.kotoba

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelManagerSheet(
    store: Store,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dlState by ModelManager.downloadState.collectAsState()
    val installed by ModelManager.installedIds.collectAsState()
    val engineState by AiEngine.state.collectAsState()

    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        ModelManager.refreshInstalled(ctx)
    }

    val ramGb = remember { ModelManager.totalRamGb(ctx) }
    val freeMb = remember { ModelManager.availRamMb(ctx) }
    val supportedAbi = remember { ModelManager.isSupportedAbi() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Offline On-Device AI",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "Download once (~138–230 MB) · Zero API keys · Works 100% offline",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            // Device & Engine status pill
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Column(Modifier.padding(12.dp)) {
                    val statusText = when (val s = engineState) {
                        is AiEngineState.Ready -> "Active in RAM: ${s.modelName}"
                        is AiEngineState.Loading -> "Loading ${s.modelName}…"
                        is AiEngineState.Unavailable -> s.reason
                        AiEngineState.Unloaded -> if (installed.isEmpty()) "No AI model downloaded yet" else "Model downloaded & ready to load on demand"
                    }
                    Text(statusText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "RAM: ${String.format("%.1f", ramGb)} GB (${freeMb} MB free) · CPU: ${if (supportedAbi) "64-bit native ✓" else "32-bit device (corpus mode)"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (installed.isNotEmpty() && supportedAbi) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            testing = true
                            testResult = null
                            scope.launch {
                                testResult = AiEngine.runSanityCheck(ctx, store.aiModelId)
                                testing = false
                            }
                        },
                        enabled = !testing,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (testing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Testing…")
                        } else {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Test AI Model")
                        }
                    }
                    if (engineState is AiEngineState.Ready) {
                        TextButton(onClick = { scope.launch { AiEngine.unload() } }) {
                            Text("Free RAM")
                        }
                    }
                }
                testResult?.let { res ->
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(res, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Choose an AI pack", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))

            AiModelCatalog.models.forEach { spec ->
                val isInstalled = spec.id in installed
                val isSelected = store.aiModelId == spec.id
                val dl = dlState
                val isDownloadingThis = dl is DownloadState.Downloading && dl.modelId == spec.id
                val isVerifyingThis = dl is DownloadState.Verifying && dl.modelId == spec.id
                val errorThis = (dl as? DownloadState.Error)?.takeIf { it.modelId == spec.id }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected && isInstalled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        if (isSelected && isInstalled) 2.dp else 1.dp,
                        if (isSelected && isInstalled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(spec.name, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(2.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (spec.recommended) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        spec.badge,
                                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (isInstalled) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = "Installed", tint = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(spec.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Text("Best for: ${spec.strengths}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)

                        if (isDownloadingThis) {
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { dl.progress },
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "${ModelManager.formatBytes(dl.downloadedBytes)} / ${ModelManager.formatBytes(dl.totalBytes)} (${dl.percent}%)",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (dl.speedBytesPerSec > 0) {
                                    Text(
                                        "${ModelManager.formatBytes(dl.speedBytesPerSec)}/s",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { ModelManager.cancelDownload() },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Pause / Cancel") }
                        } else if (isVerifyingThis) {
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Verifying GGUF model integrity…", style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            if (errorThis != null) {
                                Spacer(Modifier.height(6.dp))
                                Text(errorThis.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isInstalled) {
                                    Button(
                                        onClick = {
                                            store.setSelectedAiModel(spec.id)
                                            scope.launch { AiEngine.ensureLoaded(ctx, spec.id) }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(if (isSelected && AiEngine.loadedModelId == spec.id) "Active Model ✓" else "Use This Model")
                                    }
                                    IconButton(
                                        onClick = { scope.launch { ModelManager.deleteModel(ctx, spec) } }
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete model", tint = MaterialTheme.colorScheme.error)
                                    }
                                } else {
                                    val anyBusy = dlState is DownloadState.Downloading || dlState is DownloadState.Verifying
                                    Button(
                                        onClick = {
                                            store.setSelectedAiModel(spec.id)
                                            scope.launch {
                                                ModelManager.download(ctx, spec) { downloadedSpec ->
                                                    AiEngine.ensureLoaded(ctx, downloadedSpec.id)
                                                }
                                            }
                                        },
                                        enabled = !anyBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Download (${spec.sizeMb} MB)")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
