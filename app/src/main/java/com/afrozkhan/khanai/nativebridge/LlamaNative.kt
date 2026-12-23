package com.afrozkhan.khanai.nativebridge

/**
 * JNI bridge to libkhan_llama.so (llama.cpp).
 * All methods MUST be invoked off the Main/UI thread.
 */
object LlamaNative {

    private var libraryLoaded = false
    private var loadError: String? = null

    init {
        try {
            System.loadLibrary("khan_llama")
            libraryLoaded = true
        } catch (t: Throwable) {
            libraryLoaded = false
            loadError = t.message ?: "Failed to load native inference library libkhan_llama.so"
        }
    }

    fun isAvailable(): Boolean = libraryLoaded
    fun getLoadError(): String? = loadError

    fun interface TokenCallback {
        /** Return true to continue streaming, false to stop generation immediately. */
        fun onToken(token: String): Boolean
    }

    external fun nativeGetBackendInfo(): String

    external fun nativeLoadModel(
        modelPath: String,
        mmprojPath: String?,
        nCtx: Int,
        nThreads: Int,
        nBatch: Int,
        nUbatch: Int,
        nGpuLayers: Int,
        useMmap: Boolean,
        useMlock: Boolean,
        flashAttn: Boolean,
        kvCacheTypeCode: Int
    ): Boolean

    external fun nativeUnloadModel()

    external fun nativeCancelGeneration()

    external fun nativeGenerate(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        minP: Float,
        repeatPenalty: Float,
        freqPenalty: Float,
        presencePenalty: Float,
        seed: Int,
        callback: TokenCallback
    ): Int
}
