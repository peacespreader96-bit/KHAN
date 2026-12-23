package com.afrozkhan.khanai.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.afrozkhan.khanai.data.local.AppPreferences
import com.afrozkhan.khanai.di.AppContainer
import com.afrozkhan.khanai.hardware.InferenceConfig
import com.afrozkhan.khanai.hardware.KvCacheQuant
import com.afrozkhan.khanai.hardware.PerformancePreset
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    prefs: AppPreferences
) {
    val scope = rememberCoroutineScope()
    val hw = remember { container.hardwareDetector.inspect() }
    val cfg = prefs.inference
    var systemPromptDraft by remember(cfg.systemPrompt) { mutableStateOf(cfg.systemPrompt) }

    fun save(updated: InferenceConfig) {
        scope.launch {
            container.settingsRepository.updateInference(updated.validatedFor(hw))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Performance & Model Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        // Hardware Profile Card
        item {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Detected Hardware Profile", fontWeight = FontWeight.Bold)
                    Text("Device: ${hw.deviceModel}", style = MaterialTheme.typography.bodySmall)
                    Text("SoC: ${hw.socLabel} (${hw.cpuCores} cores)", style = MaterialTheme.typography.bodySmall)
                    Text("RAM: ${hw.availableRamMb} MB free / ${hw.totalRamMb} MB total", style = MaterialTheme.typography.bodySmall)
                    Text("Thermal State: ${hw.thermalLevel.label} • Vulkan: ${hw.vulkanSupported} • OpenCL: ${hw.openClPresent}", style = MaterialTheme.typography.bodySmall)
                    Text(hw.recommendedModelNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // 3 Performance Presets
        item {
            Text("Performance Presets", style = MaterialTheme.typography.titleMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PerformancePreset.entries.forEach { preset ->
                    val selected = cfg.preset == preset
                    if (selected) {
                        Button(onClick = { save(InferenceConfig.forPreset(preset, hw)) }, modifier = Modifier.weight(1f)) {
                            Text(preset.title)
                        }
                    } else {
                        OutlinedButton(onClick = { save(InferenceConfig.forPreset(preset, hw)) }, modifier = Modifier.weight(1f)) {
                            Text(preset.title)
                        }
                    }
                }
            }
        }

        // Appearance & Voice
        item {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    ToggleRow("Dark Theme (Default)", prefs.darkTheme) {
                        scope.launch { container.settingsRepository.setDarkTheme(it) }
                    }
                    ToggleRow("Auto-Speak Assistant Replies (TTS)", prefs.ttsAutoSpeak) {
                        scope.launch { container.settingsRepository.setTtsAutoSpeak(it) }
                    }
                }
            }
        }

        // Manual Validated Engine Controls
        item {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Engine Parameters (Validated against llama.cpp)", fontWeight = FontWeight.Bold)

                    LabeledSlider("Temperature", cfg.temperature, 0.0f..1.5f, "${"%.2f".format(cfg.temperature)}") {
                        save(cfg.copy(temperature = it))
                    }
                    LabeledSlider("Top-K", cfg.topK.toFloat(), 1f..128f, "${cfg.topK}") {
                        save(cfg.copy(topK = it.toInt()))
                    }
                    LabeledSlider("Top-P", cfg.topP, 0.1f..1.0f, "${"%.2f".format(cfg.topP)}") {
                        save(cfg.copy(topP = it))
                    }
                    LabeledSlider("Min-P", cfg.minP, 0.0f..0.4f, "${"%.2f".format(cfg.minP)}") {
                        save(cfg.copy(minP = it))
                    }
                    LabeledSlider("Repetition Penalty", cfg.repeatPenalty, 1.0f..1.5f, "${"%.2f".format(cfg.repeatPenalty)}") {
                        save(cfg.copy(repeatPenalty = it))
                    }
                    LabeledSlider("Max Output Tokens", cfg.maxTokens.toFloat(), 128f..4096f, "${cfg.maxTokens}") {
                        save(cfg.copy(maxTokens = it.toInt()))
                    }
                    LabeledSlider("Context Length", cfg.contextLength.toFloat(), 512f..8192f, "${cfg.contextLength}") {
                        save(cfg.copy(contextLength = it.toInt()))
                    }
                    LabeledSlider("CPU Threads", cfg.cpuThreads.toFloat(), 1f..hw.cpuCores.toFloat().coerceAtMost(8f), "${cfg.cpuThreads}") {
                        save(cfg.copy(cpuThreads = it.toInt()))
                    }

                    Text("KV Cache Quantization", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        KvCacheQuant.entries.forEach { kv ->
                            OutlinedButton(onClick = { save(cfg.copy(kvCacheQuant = kv)) }) {
                                Text(if (cfg.kvCacheQuant == kv) "${kv.name} *" else kv.name)
                            }
                        }
                    }

                    ToggleRow("Flash Attention", cfg.flashAttention) { save(cfg.copy(flashAttention = it)) }
                    ToggleRow("Memory-Map Weights (mmap)", cfg.useMmap) { save(cfg.copy(useMmap = it)) }
                }
            }
        }

        // System Prompt
        item {
            OutlinedTextField(
                value = systemPromptDraft,
                onValueChange = { systemPromptDraft = it },
                label = { Text("System Prompt") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Button(onClick = { save(cfg.copy(systemPrompt = systemPromptDraft)) }) {
                Text("Save System Prompt")
            }
        }

        // Developer Credit
        item {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("KHAN AI — Local Intelligence", fontWeight = FontWeight.Bold)
                    Text("Developer: Afroz Khan • Instagram: @ans_afroz_khan", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(valueLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}
