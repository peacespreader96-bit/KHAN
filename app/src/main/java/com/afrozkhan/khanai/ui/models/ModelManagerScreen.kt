package com.afrozkhan.khanai.ui.models

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.afrozkhan.khanai.data.local.AppPreferences
import com.afrozkhan.khanai.data.local.LocalModelEntity
import com.afrozkhan.khanai.di.AppContainer
import com.afrozkhan.khanai.engine.HfModelSummary
import kotlinx.coroutines.launch

@Composable
fun ModelManagerScreen(
    container: AppContainer,
    prefs: AppPreferences
) {
    val scope = rememberCoroutineScope()
    val models by container.database.modelDao().observeModels().collectAsState(initial = emptyList())
    val dlProgress by container.modelManager.downloadState.collectAsState()
    val hw = remember { container.hardwareDetector.inspect() }

    var hfQuery by remember { mutableStateOf("") }
    var hfResults by remember { mutableStateOf<List<HfModelSummary>>(emptyList()) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var pendingMmprojModel by remember { mutableStateOf<LocalModelEntity?>(null) }

    val ggufPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                feedback = "Importing GGUF..."
                container.modelManager.importLocalGguf(uri)
                    .onSuccess { feedback = "Imported ${it.name} (${it.quantType})" }
                    .onFailure { feedback = it.message }
            }
        }
    }

    val mmprojPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pendingMmprojModel
        if (uri != null && target != null) {
            scope.launch {
                container.modelManager.attachMmproj(target, uri)
                    .onSuccess { feedback = "Paired vision projector with ${it.name}" }
                    .onFailure { feedback = it.message }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("GGUF Model Manager", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                text = "${hw.deviceModel} • ${hw.socLabel} • ${hw.recommendedModelNote}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { ggufPicker.launch(arrayOf("*/*")) }) {
                    Text("Import Local .gguf")
                }
                OutlinedButton(onClick = {
                    scope.launch { container.inferenceEngine.unloadModel(); feedback = "Model unloaded." }
                }) {
                    Text("Unload Active")
                }
            }
        }

        feedback?.let { msg ->
            item {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                    Text(msg, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        dlProgress?.let { dl ->
            item {
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp)) {
                    Column(modifier = Modifier.padding(12.dp).fillMaxWidth()) {
                        Text("Download: ${dl.fileName}", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { dl.percent }, modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "${dl.downloadedBytes / (1024 * 1024)} MB / ${if (dl.totalBytes > 0) "${dl.totalBytes / (1024 * 1024)} MB" else "?"}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (dl.isDownloading) {
                                TextButton(onClick = { container.modelManager.pauseDownload() }) { Text("Pause") }
                            } else {
                                TextButton(onClick = {
                                    scope.launch {
                                        container.modelManager.downloadGgufResumable(dl.url, dl.fileName)
                                    }
                                }) { Text("Resume / Retry") }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Hugging Face GGUF Discovery", style = MaterialTheme.typography.titleMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hfQuery,
                    onValueChange = { hfQuery = it },
                    placeholder = { Text("e.g. Qwen2.5 3B GGUF") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    scope.launch {
                        container.modelManager.searchHuggingFaceGguf(hfQuery.ifBlank { "Qwen2.5-3B-Instruct-GGUF" })
                            .onSuccess { hfResults = it }
                            .onFailure { feedback = it.message }
                    }
                }) { Text("Search") }
            }
        }

        items(hfResults, key = { it.repoId }) { repo ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(repo.repoId, fontWeight = FontWeight.Medium)
                        Text("${repo.downloads} downloads", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = {
                        scope.launch {
                            container.modelManager.fetchRepoGgufFiles(repo.repoId).onSuccess { files ->
                                val best = files.firstOrNull { it.contains("Q4_K_M", ignoreCase = true) } ?: files.firstOrNull()
                                if (best != null) {
                                    val url = "https://huggingface.co/${repo.repoId}/resolve/main/$best"
                                    container.modelManager.downloadGgufResumable(url, best.substringAfterLast('/'))
                                } else {
                                    feedback = "No .gguf files found in ${repo.repoId}"
                                }
                            }.onFailure { feedback = it.message }
                        }
                    }) { Text("Download Q4") }
                }
            }
        }

        item {
            Text("Installed Models (${models.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(models, key = { it.id }) { model ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(model.name, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${model.architecture} • ${model.quantType} • ${model.fileSizeBytes / (1024 * 1024)} MB" +
                            (if (model.supportsVision) " • Vision Ready" else "") +
                            (if (model.supportsReasoning) " • Reasoning" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = container.modelManager.checkCompatibility(model, hw),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            scope.launch {
                                container.inferenceEngine.loadModel(model, prefs.inference)
                                    .onSuccess { ms -> feedback = "Loaded ${model.name} in ${ms} ms" }
                                    .onFailure { feedback = it.message }
                            }
                        }) { Text("Load") }

                        OutlinedButton(onClick = {
                            pendingMmprojModel = model
                            mmprojPicker.launch(arrayOf("*/*"))
                        }) { Text("Pair mmproj") }

                        TextButton(onClick = {
                            scope.launch { container.modelManager.deleteModel(model) }
                        }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}
