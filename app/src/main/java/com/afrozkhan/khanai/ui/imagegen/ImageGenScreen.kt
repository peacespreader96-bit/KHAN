package com.afrozkhan.khanai.ui.imagegen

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
import com.afrozkhan.khanai.data.local.ImageModelEntity
import com.afrozkhan.khanai.di.AppContainer
import com.afrozkhan.khanai.engine.ImageGenParams
import com.afrozkhan.khanai.engine.ImageGenState
import kotlinx.coroutines.launch

@Composable
fun ImageGenScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val packages by container.database.imageModelDao().observeImageModels().collectAsState(initial = emptyList())
    val genState by container.imageGenSubsystem.state.collectAsState()

    var selectedModel by remember { mutableStateOf<ImageModelEntity?>(null) }
    var prompt by remember { mutableStateOf("") }
    var negativePrompt by remember { mutableStateOf("") }
    var stepsText by remember { mutableStateOf("20") }
    var seedText by remember { mutableStateOf("-1") }
    var resolution by remember { mutableStateOf(512) }
    var notice by remember { mutableStateOf<String?>(null) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                notice = "Inspecting & validating ZIP safely..."
                container.imageGenSubsystem.importZipModel(uri, uri.lastPathSegment ?: "Image Model")
                    .onSuccess {
                        selectedModel = it
                        notice = "${it.format}: ${it.validationSummary}"
                    }
                    .onFailure { notice = it.message }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Image Generation Subsystem", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Safe ZIP importer inspects Diffusers, Safetensors, and MNN/QNN packages without ever executing extracted files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream")) }) {
                Text("Import Model ZIP")
            }
        }

        notice?.let { msg ->
            item {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                    Text(msg, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Prompt") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = negativePrompt,
                onValueChange = { negativePrompt = it },
                label = { Text("Negative Prompt (Optional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = stepsText,
                    onValueChange = { stepsText = it.filter(Char::isDigit) },
                    label = { Text("Steps") },
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = seedText,
                    onValueChange = { seedText = it },
                    label = { Text("Seed (-1 random)") },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(256, 384, 512).forEach { res ->
                    OutlinedButton(onClick = { resolution = res }) {
                        Text(if (resolution == res) "${res}px *" else "${res}px")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = selectedModel != null && prompt.isNotBlank(),
                    onClick = {
                        val model = selectedModel ?: return@Button
                        scope.launch {
                            container.imageGenSubsystem.generateImage(
                                model,
                                ImageGenParams(
                                    prompt = prompt,
                                    negativePrompt = negativePrompt,
                                    width = resolution,
                                    height = resolution,
                                    steps = stepsText.toIntOrNull()?.coerceIn(4, 50) ?: 20,
                                    seed = seedText.toLongOrNull() ?: -1L
                                )
                            )
                        }
                    }
                ) { Text("Generate") }

                if (genState is ImageGenState.Running) {
                    OutlinedButton(onClick = { container.imageGenSubsystem.cancel() }) { Text("Cancel") }
                }
            }
        }

        if (genState is ImageGenState.Error) {
            item {
                Surface(color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        (genState as ImageGenState.Error).message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(10.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            Text("Imported Packages (${packages.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(packages, key = { it.id }) { pkg ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("${pkg.name} [${pkg.format}]", fontWeight = FontWeight.Bold)
                    Text(pkg.validationSummary, style = MaterialTheme.typography.bodySmall)
                    if (pkg.missingFilesJoined.isNotBlank()) {
                        Text(
                            "Missing: ${pkg.missingFilesJoined.replace("|", ", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { selectedModel = pkg }) {
                            Text(if (selectedModel?.id == pkg.id) "Selected" else "Select")
                        }
                        TextButton(onClick = { scope.launch { container.imageGenSubsystem.deleteImageModel(pkg) } }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
