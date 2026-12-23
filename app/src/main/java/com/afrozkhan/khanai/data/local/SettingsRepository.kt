package com.afrozkhan.khanai.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.afrozkhan.khanai.hardware.AccelerationBackend
import com.afrozkhan.khanai.hardware.InferenceConfig
import com.afrozkhan.khanai.hardware.KvCacheQuant
import com.afrozkhan.khanai.hardware.PerformancePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.khanDataStore by preferencesDataStore(name = "khan_ai_prefs")

data class AppPreferences(
    val darkTheme: Boolean = true,
    val webSearchEnabled: Boolean = false,
    val ttsAutoSpeak: Boolean = false,
    val inference: InferenceConfig = InferenceConfig()
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val WEB_SEARCH = booleanPreferencesKey("web_search")
        val TTS_AUTO = booleanPreferencesKey("tts_auto")
        val PRESET = stringPreferencesKey("preset")
        val TEMP = floatPreferencesKey("temp")
        val TOP_K = intPreferencesKey("top_k")
        val TOP_P = floatPreferencesKey("top_p")
        val MIN_P = floatPreferencesKey("min_p")
        val REPEAT_PENALTY = floatPreferencesKey("repeat_penalty")
        val FREQ_PENALTY = floatPreferencesKey("freq_penalty")
        val PRES_PENALTY = floatPreferencesKey("pres_penalty")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val CTX_LEN = intPreferencesKey("ctx_len")
        val THREADS = intPreferencesKey("threads")
        val BATCH = intPreferencesKey("batch")
        val UBATCH = intPreferencesKey("ubatch")
        val GPU_LAYERS = intPreferencesKey("gpu_layers")
        val FLASH_ATTN = booleanPreferencesKey("flash_attn")
        val KV_QUANT = stringPreferencesKey("kv_quant")
        val USE_MMAP = booleanPreferencesKey("use_mmap")
        val SEED = intPreferencesKey("seed")
        val BACKEND = stringPreferencesKey("backend")
        val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        val THINKING_MODE = booleanPreferencesKey("thinking_mode")
    }

    val preferencesFlow: Flow<AppPreferences> = context.khanDataStore.data.map { p ->
        val def = InferenceConfig()
        AppPreferences(
            darkTheme = p[Keys.DARK_THEME] ?: true,
            webSearchEnabled = p[Keys.WEB_SEARCH] ?: false,
            ttsAutoSpeak = p[Keys.TTS_AUTO] ?: false,
            inference = InferenceConfig(
                preset = runCatching { PerformancePreset.valueOf(p[Keys.PRESET] ?: def.preset.name) }
                    .getOrDefault(def.preset),
                temperature = p[Keys.TEMP] ?: def.temperature,
                topK = p[Keys.TOP_K] ?: def.topK,
                topP = p[Keys.TOP_P] ?: def.topP,
                minP = p[Keys.MIN_P] ?: def.minP,
                repeatPenalty = p[Keys.REPEAT_PENALTY] ?: def.repeatPenalty,
                frequencyPenalty = p[Keys.FREQ_PENALTY] ?: def.frequencyPenalty,
                presencePenalty = p[Keys.PRES_PENALTY] ?: def.presencePenalty,
                maxTokens = p[Keys.MAX_TOKENS] ?: def.maxTokens,
                contextLength = p[Keys.CTX_LEN] ?: def.contextLength,
                cpuThreads = p[Keys.THREADS] ?: def.cpuThreads,
                batchSize = p[Keys.BATCH] ?: def.batchSize,
                microBatchSize = p[Keys.UBATCH] ?: def.microBatchSize,
                gpuOffloadLayers = p[Keys.GPU_LAYERS] ?: def.gpuOffloadLayers,
                flashAttention = p[Keys.FLASH_ATTN] ?: def.flashAttention,
                kvCacheQuant = runCatching { KvCacheQuant.valueOf(p[Keys.KV_QUANT] ?: def.kvCacheQuant.name) }
                    .getOrDefault(def.kvCacheQuant),
                useMmap = p[Keys.USE_MMAP] ?: def.useMmap,
                useMlock = false,
                seed = p[Keys.SEED] ?: def.seed,
                backend = runCatching { AccelerationBackend.valueOf(p[Keys.BACKEND] ?: def.backend.name) }
                    .getOrDefault(def.backend),
                systemPrompt = p[Keys.SYSTEM_PROMPT] ?: def.systemPrompt,
                thinkingModeEnabled = p[Keys.THINKING_MODE] ?: def.thinkingModeEnabled
            )
        )
    }

    suspend fun updateInference(config: InferenceConfig) {
        context.khanDataStore.edit { p ->
            p[Keys.PRESET] = config.preset.name
            p[Keys.TEMP] = config.temperature
            p[Keys.TOP_K] = config.topK
            p[Keys.TOP_P] = config.topP
            p[Keys.MIN_P] = config.minP
            p[Keys.REPEAT_PENALTY] = config.repeatPenalty
            p[Keys.FREQ_PENALTY] = config.frequencyPenalty
            p[Keys.PRES_PENALTY] = config.presencePenalty
            p[Keys.MAX_TOKENS] = config.maxTokens
            p[Keys.CTX_LEN] = config.contextLength
            p[Keys.THREADS] = config.cpuThreads
            p[Keys.BATCH] = config.batchSize
            p[Keys.UBATCH] = config.microBatchSize
            p[Keys.GPU_LAYERS] = config.gpuOffloadLayers
            p[Keys.FLASH_ATTN] = config.flashAttention
            p[Keys.KV_QUANT] = config.kvCacheQuant.name
            p[Keys.USE_MMAP] = config.useMmap
            p[Keys.SEED] = config.seed
            p[Keys.BACKEND] = config.backend.name
            p[Keys.SYSTEM_PROMPT] = config.systemPrompt
            p[Keys.THINKING_MODE] = config.thinkingModeEnabled
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.khanDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setWebSearchEnabled(enabled: Boolean) {
        context.khanDataStore.edit { it[Keys.WEB_SEARCH] = enabled }
    }

    suspend fun setTtsAutoSpeak(enabled: Boolean) {
        context.khanDataStore.edit { it[Keys.TTS_AUTO] = enabled }
    }
}
