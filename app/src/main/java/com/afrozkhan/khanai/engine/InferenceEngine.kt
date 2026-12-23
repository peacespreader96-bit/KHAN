package com.afrozkhan.khanai.engine

import com.afrozkhan.khanai.data.local.ChatMessageEntity
import com.afrozkhan.khanai.data.local.LocalModelEntity
import com.afrozkhan.khanai.hardware.DeviceHardwareDetector
import com.afrozkhan.khanai.hardware.InferenceConfig
import com.afrozkhan.khanai.nativebridge.LlamaNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

sealed class EngineStatus {
    data object Idle : EngineStatus()
    data class Loading(val modelName: String) : EngineStatus()
    data class Ready(val model: LocalModelEntity, val loadTimeMs: Long) : EngineStatus()
    data class Generating(val model: LocalModelEntity, val tokensPerSec: Float) : EngineStatus()
    data class Error(val message: String) : EngineStatus()
}

data class GenerationMetrics(
    val fullRawText: String,
    val thinkingText: String,
    val answerText: String,
    val tokenCount: Int,
    val tokensPerSec: Float,
    val ttftMs: Long
)

class InferenceEngine(
    private val hardwareDetector: DeviceHardwareDetector
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val nativeDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Idle)
    val status: StateFlow<EngineStatus> = _status.asStateFlow()

    private var activeModel: LocalModelEntity? = null
    private var activeConfig: InferenceConfig? = null

    fun currentModel(): LocalModelEntity? = activeModel

    suspend fun loadModel(model: LocalModelEntity, rawConfig: InferenceConfig): Result<Long> =
        withContext(nativeDispatcher) {
            if (!LlamaNative.isAvailable()) {
                val err = LlamaNative.getLoadError() ?: "Native llama.cpp library unavailable."
                _status.value = EngineStatus.Error(err)
                return@withContext Result.failure(IllegalStateException(err))
            }

            val modelFile = File(model.filePath)
            if (!modelFile.exists() || !modelFile.canRead()) {
                val err = "Model file missing or unreadable: ${modelFile.name}"
                _status.value = EngineStatus.Error(err)
                return@withContext Result.failure(IllegalStateException(err))
            }

            val hw = hardwareDetector.inspect()
            val config = rawConfig.validatedFor(hw)

            // Guard against OOM before native allocation
            if (model.estimatedRamMb > hw.availableRamMb + 400L) {
                val err = "Not enough free RAM (${hw.availableRamMb} MB free, ~${model.estimatedRamMb} MB needed). Close background apps or choose a smaller GGUF."
                _status.value = EngineStatus.Error(err)
                return@withContext Result.failure(IllegalStateException(err))
            }

            // Skip redundant reload if same model & context config already loaded
            if (activeModel?.id == model.id && activeConfig?.contextLength == config.contextLength &&
                activeConfig?.cpuThreads == config.cpuThreads && activeConfig?.kvCacheQuant == config.kvCacheQuant
            ) {
                return@withContext Result.success(0L)
            }

            _status.value = EngineStatus.Loading(model.name)
            val start = System.currentTimeMillis()
            val ok = LlamaNative.nativeLoadModel(
                modelPath = model.filePath,
                mmprojPath = model.mmprojPath,
                nCtx = config.contextLength,
                nThreads = config.cpuThreads,
                nBatch = config.batchSize,
                nUbatch = config.microBatchSize,
                nGpuLayers = config.gpuOffloadLayers,
                useMmap = config.useMmap,
                useMlock = config.useMlock,
                flashAttn = config.flashAttention,
                kvCacheTypeCode = config.kvCacheQuant.code
            )
            val elapsed = System.currentTimeMillis() - start

            if (ok) {
                activeModel = model
                activeConfig = config
                _status.value = EngineStatus.Ready(model, elapsed)
                Result.success(elapsed)
            } else {
                activeModel = null
                val err = "llama.cpp failed to load ${model.name}. Verify GGUF integrity or lower context length."
                _status.value = EngineStatus.Error(err)
                Result.failure(IllegalStateException(err))
            }
        }

    suspend fun unloadModel() = withContext(nativeDispatcher) {
        if (LlamaNative.isAvailable()) {
            LlamaNative.nativeUnloadModel()
        }
        activeModel = null
        activeConfig = null
        _status.value = EngineStatus.Idle
    }

    fun stopGeneration() {
        if (LlamaNative.isAvailable()) {
            LlamaNative.nativeCancelGeneration()
        }
    }

    suspend fun generateReply(
        history: List<ChatMessageEntity>,
        systemPrompt: String,
        extraContextBlock: String,
        rawConfig: InferenceConfig,
        onStreamUpdate: (thinking: String, answer: String, tps: Float) -> Unit
    ): Result<GenerationMetrics> = withContext(nativeDispatcher) {
        val model = activeModel
            ?: return@withContext Result.failure(IllegalStateException("No GGUF model loaded."))

        val hw = hardwareDetector.inspect()
        val config = rawConfig.validatedFor(hw)
        val prompt = buildChatPrompt(
            systemPrompt = systemPrompt,
            extraContextBlock = extraContextBlock,
            history = history,
            thinkingEnabled = config.thinkingModeEnabled && model.supportsReasoning
        )

        val sb = StringBuilder()
        val startNs = System.nanoTime()
        var firstTokenNs = 0L
        var tokens = 0

        _status.value = EngineStatus.Generating(model, 0f)

        val count = LlamaNative.nativeGenerate(
            prompt = prompt,
            maxTokens = config.maxTokens,
            temperature = config.temperature,
            topK = config.topK,
            topP = config.topP,
            minP = config.minP,
            repeatPenalty = config.repeatPenalty,
            freqPenalty = config.frequencyPenalty,
            presencePenalty = config.presencePenalty,
            seed = config.seed,
            callback = LlamaNative.TokenCallback { piece ->
                if (firstTokenNs == 0L) firstTokenNs = System.nanoTime()
                tokens += 1
                sb.append(piece)
                val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                val tps = (tokens / elapsedSec).toFloat()
                if (tokens % 2 == 0 || piece.contains("\n")) {
                    val parsed = ReasoningParser.parse(sb.toString())
                    _status.value = EngineStatus.Generating(model, tps)
                    onStreamUpdate(parsed.thinking, parsed.answer, tps)
                }
                true
            }
        )

        val totalSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
        val finalTps = if (tokens > 0) (tokens / totalSec).toFloat() else 0f
        val ttftMs = if (firstTokenNs > 0L) (firstTokenNs - startNs) / 1_000_000L else 0L
        val parsed = ReasoningParser.parse(sb.toString())
        onStreamUpdate(parsed.thinking, parsed.answer, finalTps)
        _status.value = EngineStatus.Ready(model, 0L)

        if (count < 0) {
            return@withContext Result.failure(IllegalStateException("Native generation error code $count"))
        }

        Result.success(
            GenerationMetrics(
                fullRawText = sb.toString(),
                thinkingText = parsed.thinking,
                answerText = parsed.answer,
                tokenCount = tokens,
                tokensPerSec = finalTps,
                ttftMs = ttftMs
            )
        )
    }

    private fun buildChatPrompt(
        systemPrompt: String,
        extraContextBlock: String,
        history: List<ChatMessageEntity>,
        thinkingEnabled: Boolean
    ): String {
        val sb = StringBuilder()
        sb.append("<|im_start|>system\n")
        sb.append(systemPrompt.trim())
        if (thinkingEnabled) {
            sb.append("\nWhen solving complex problems, put your step-by-step reasoning inside <think>...</think> tags before your final answer.")
        }
        if (extraContextBlock.isNotBlank()) {
            sb.append("\n\nReference Context:\n").append(extraContextBlock.trim())
        }
        sb.append("<|im_end|>\n")

        for (msg in history.takeLast(14)) {
            val role = if (msg.role == "assistant") "assistant" else "user"
            sb.append("<|im_start|>").append(role).append("\n")
            sb.append(msg.content.trim())
            sb.append("<|im_end|>\n")
        }
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }
}
