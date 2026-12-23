package com.afrozkhan.khanai.hardware

enum class PerformancePreset(val title: String, val summary: String) {
    SPEED("SPEED", "Fastest token streaming and lowest RAM usage"),
    BALANCED("BALANCED", "Balanced speed, quality, and thermal headroom"),
    QUALITY("QUALITY", "Higher context and richer sampling within safe limits")
}

enum class KvCacheQuant(val code: Int, val label: String) {
    F16(0, "F16 (Default)"),
    Q8_0(1, "Q8_0 (Balanced RAM)"),
    Q4_0(2, "Q4_0 (Low RAM)")
}

data class InferenceConfig(
    val preset: PerformancePreset = PerformancePreset.BALANCED,
    val temperature: Float = 0.7f,
    val topK: Int = 40,
    val topP: Float = 0.9f,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val frequencyPenalty: Float = 0.0f,
    val presencePenalty: Float = 0.0f,
    val maxTokens: Int = 1024,
    val contextLength: Int = 2048,
    val cpuThreads: Int = 4,
    val batchSize: Int = 512,
    val microBatchSize: Int = 256,
    val gpuOffloadLayers: Int = 0,
    val flashAttention: Boolean = true,
    val kvCacheQuant: KvCacheQuant = KvCacheQuant.Q8_0,
    val useMmap: Boolean = true,
    val useMlock: Boolean = false,
    val seed: Int = -1,
    val backend: AccelerationBackend = AccelerationBackend.AUTO,
    val systemPrompt: String = "You are KHAN AI, a fast, accurate, helpful local assistant running on-device.",
    val thinkingModeEnabled: Boolean = false
) {
    /**
     * Clamps every parameter against real llama.cpp + Android hardware limits
     * so no setting can crash or silently misbehave.
     */
    fun validatedFor(hw: HardwareProfile): InferenceConfig {
        val maxSafeCtx = when {
            hw.safeModelBudgetMb < 1800 -> 2048
            hw.safeModelBudgetMb < 3200 -> 4096
            else -> 8192
        }
        val safeThreads = cpuThreads.coerceIn(1, hw.cpuCores.coerceAtMost(8))
        val effectiveThreads = (safeThreads * hw.thermalLevel.threadScale).toInt().coerceAtLeast(1)
        val safeBatch = batchSize.coerceIn(64, 1024)
        val safeUbatch = microBatchSize.coerceIn(32, safeBatch)
        val safeGpuLayers = if (backend == AccelerationBackend.VULKAN_EXPERIMENTAL && hw.vulkanSupported) {
            gpuOffloadLayers.coerceIn(0, 64)
        } else {
            0
        }
        // mlock is restricted on unrooted Android kernels (low RLIMIT_MEMLOCK), keep safe
        val safeMlock = false

        return copy(
            temperature = temperature.coerceIn(0.0f, 2.0f),
            topK = topK.coerceIn(1, 200),
            topP = topP.coerceIn(0.05f, 1.0f),
            minP = minP.coerceIn(0.0f, 0.5f),
            repeatPenalty = repeatPenalty.coerceIn(1.0f, 2.0f),
            frequencyPenalty = frequencyPenalty.coerceIn(0.0f, 2.0f),
            presencePenalty = presencePenalty.coerceIn(0.0f, 2.0f),
            maxTokens = maxTokens.coerceIn(64, 4096),
            contextLength = contextLength.coerceIn(512, maxSafeCtx),
            cpuThreads = effectiveThreads,
            batchSize = safeBatch,
            microBatchSize = safeUbatch,
            gpuOffloadLayers = safeGpuLayers,
            useMlock = safeMlock
        )
    }

    companion object {
        fun forPreset(preset: PerformancePreset, hw: HardwareProfile): InferenceConfig {
            val base = when (preset) {
                PerformancePreset.SPEED -> InferenceConfig(
                    preset = preset,
                    temperature = 0.6f,
                    topK = 32,
                    topP = 0.85f,
                    minP = 0.08f,
                    maxTokens = 768,
                    contextLength = minOf(2048, hw.recommendedContext),
                    cpuThreads = hw.recommendedThreads,
                    batchSize = 512,
                    microBatchSize = 256,
                    flashAttention = true,
                    kvCacheQuant = KvCacheQuant.Q4_0
                )
                PerformancePreset.BALANCED -> InferenceConfig(
                    preset = preset,
                    temperature = 0.7f,
                    topK = 40,
                    topP = 0.9f,
                    minP = 0.05f,
                    maxTokens = 1024,
                    contextLength = hw.recommendedContext,
                    cpuThreads = hw.recommendedThreads,
                    batchSize = 512,
                    microBatchSize = 256,
                    flashAttention = true,
                    kvCacheQuant = KvCacheQuant.Q8_0
                )
                PerformancePreset.QUALITY -> InferenceConfig(
                    preset = preset,
                    temperature = 0.75f,
                    topK = 64,
                    topP = 0.95f,
                    minP = 0.03f,
                    maxTokens = 2048,
                    contextLength = minOf(4096, hw.recommendedContext + 1024),
                    cpuThreads = hw.recommendedThreads,
                    batchSize = 256,
                    microBatchSize = 128,
                    flashAttention = true,
                    kvCacheQuant = KvCacheQuant.F16
                )
            }
            return base.validatedFor(hw)
        }
    }
}
