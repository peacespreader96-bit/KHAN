#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <atomic>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"
#include "ggml.h"

#define LOG_TAG "KHAN_LLAMA"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct EngineState {
    std::mutex mutex;
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    std::string loaded_model_path;
    std::string loaded_mmproj_path;
    bool backend_initialized = false;
    std::atomic<bool> cancel_requested{false};
};

EngineState g_engine;

void android_llama_log_callback(ggml_log_level level, const char * text, void * /* user_data */) {
    if (level == GGML_LOG_LEVEL_ERROR) {
        LOGE("%s", text);
    } else if (level == GGML_LOG_LEVEL_WARN || level == GGML_LOG_LEVEL_INFO) {
        LOGI("%s", text);
    }
}

void unload_locked() {
    if (g_engine.ctx != nullptr) {
        llama_free(g_engine.ctx);
        g_engine.ctx = nullptr;
    }
    if (g_engine.model != nullptr) {
        llama_model_free(g_engine.model);
        g_engine.model = nullptr;
    }
    g_engine.loaded_model_path.clear();
    g_engine.loaded_mmproj_path.clear();
}

ggml_type parse_kv_type(int code) {
    // 0 = F16, 1 = Q8_0, 2 = Q4_0
    switch (code) {
        case 1: return GGML_TYPE_Q8_0;
        case 2: return GGML_TYPE_Q4_0;
        default: return GGML_TYPE_F16;
    }
}

std::string token_to_piece(const llama_vocab * vocab, llama_token token) {
    char buf[256];
    int n = llama_token_to_piece(vocab, token, buf, sizeof(buf), 0, true);
    if (n < 0) {
        std::vector<char> dyn(-n);
        n = llama_token_to_piece(vocab, token, dyn.data(), static_cast<int>(dyn.size()), 0, true);
        if (n > 0) return std::string(dyn.data(), n);
        return "";
    }
    return std::string(buf, n);
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_afrozkhan_khanai_nativebridge_LlamaNative_nativeGetBackendInfo(
        JNIEnv * env,
        jobject /* thiz */) {
    std::string info = llama_print_system_info();
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_afrozkhan_khanai_nativebridge_LlamaNative_nativeLoadModel(
        JNIEnv * env,
        jobject /* thiz */,
        jstring jModelPath,
        jstring jMmprojPath,
        jint nCtx,
        jint nThreads,
        jint nBatch,
        jint nUbatch,
        jint nGpuLayers,
        jboolean useMmap,
        jboolean /* useMlock */,
        jboolean flashAttn,
        jint kvCacheTypeCode) {

    std::lock_guard<std::mutex> lock(g_engine.mutex);

    if (!g_engine.backend_initialized) {
        llama_log_set(android_llama_log_callback, nullptr);
        llama_backend_init();
        g_engine.backend_initialized = true;
    }

    const char * modelPath = env->GetStringUTFChars(jModelPath, nullptr);
    const char * mmprojPath = jMmprojPath ? env->GetStringUTFChars(jMmprojPath, nullptr) : nullptr;

    unload_locked();

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = nGpuLayers;
    mparams.load_mode = useMmap ? LLAMA_LOAD_MODE_AUTO : LLAMA_LOAD_MODE_NONE;

    LOGI("Loading GGUF model: %s (gpu_layers=%d, mmap=%d)",
         modelPath, nGpuLayers, useMmap ? 1 : 0);

    g_engine.model = llama_model_load_from_file(modelPath, mparams);
    if (g_engine.model == nullptr) {
        LOGE("Failed to load GGUF model: %s", modelPath);
        env->ReleaseStringUTFChars(jModelPath, modelPath);
        if (mmprojPath) env->ReleaseStringUTFChars(jMmprojPath, mmprojPath);
        return JNI_FALSE;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(nCtx > 256 ? nCtx : 2048);
    cparams.n_batch = static_cast<uint32_t>(nBatch > 32 ? nBatch : 512);
    cparams.n_ubatch = static_cast<uint32_t>(nUbatch > 16 ? nUbatch : 256);
    cparams.n_threads = nThreads > 0 ? nThreads : 4;
    cparams.n_threads_batch = cparams.n_threads;
    cparams.flash_attn_type = flashAttn ? LLAMA_FLASH_ATTN_TYPE_ENABLED : LLAMA_FLASH_ATTN_TYPE_DISABLED;
    cparams.type_k = parse_kv_type(kvCacheTypeCode);
    cparams.type_v = parse_kv_type(kvCacheTypeCode);

    g_engine.ctx = llama_init_from_model(g_engine.model, cparams);
    if (g_engine.ctx == nullptr) {
        LOGE("Failed to initialize llama context (n_ctx=%d)", nCtx);
        unload_locked();
        env->ReleaseStringUTFChars(jModelPath, modelPath);
        if (mmprojPath) env->ReleaseStringUTFChars(jMmprojPath, mmprojPath);
        return JNI_FALSE;
    }

    g_engine.loaded_model_path = modelPath;
    if (mmprojPath != nullptr && std::strlen(mmprojPath) > 0) {
        g_engine.loaded_mmproj_path = mmprojPath;
    }

    env->ReleaseStringUTFChars(jModelPath, modelPath);
    if (mmprojPath) env->ReleaseStringUTFChars(jMmprojPath, mmprojPath);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_afrozkhan_khanai_nativebridge_LlamaNative_nativeUnloadModel(
        JNIEnv * /* env */,
        jobject /* thiz */) {
    g_engine.cancel_requested.store(true);
    std::lock_guard<std::mutex> lock(g_engine.mutex);
    unload_locked();
    LOGI("Model unloaded and native memory released.");
}

JNIEXPORT void JNICALL
Java_com_afrozkhan_khanai_nativebridge_LlamaNative_nativeCancelGeneration(
        JNIEnv * /* env */,
        jobject /* thiz */) {
    g_engine.cancel_requested.store(true);
}

JNIEXPORT jint JNICALL
Java_com_afrozkhan_khanai_nativebridge_LlamaNative_nativeGenerate(
        JNIEnv * env,
        jobject /* thiz */,
        jstring jPrompt,
        jint maxTokens,
        jfloat temperature,
        jint topK,
        jfloat topP,
        jfloat minP,
        jfloat repeatPenalty,
        jfloat freqPenalty,
        jfloat presencePenalty,
        jint seed,
        jobject callback) {

    std::lock_guard<std::mutex> lock(g_engine.mutex);
    if (g_engine.model == nullptr || g_engine.ctx == nullptr) {
        LOGE("Generate called without loaded model.");
        return -1;
    }

    const llama_vocab * vocab = llama_model_get_vocab(g_engine.model);
    g_engine.cancel_requested.store(false);
    llama_memory_clear(llama_get_memory(g_engine.ctx), true);

    const char * promptCStr = env->GetStringUTFChars(jPrompt, nullptr);
    std::string prompt(promptCStr ? promptCStr : "");
    env->ReleaseStringUTFChars(jPrompt, promptCStr);

    const int n_ctx = static_cast<int>(llama_n_ctx(g_engine.ctx));
    std::vector<llama_token> tokens(prompt.size() + 32);
    int n_prompt_tokens = llama_tokenize(
            vocab,
            prompt.c_str(),
            static_cast<int32_t>(prompt.size()),
            tokens.data(),
            static_cast<int32_t>(tokens.size()),
            true,
            true);
    if (n_prompt_tokens < 0) {
        tokens.resize(-n_prompt_tokens);
        n_prompt_tokens = llama_tokenize(
                vocab,
                prompt.c_str(),
                static_cast<int32_t>(prompt.size()),
                tokens.data(),
                static_cast<int32_t>(tokens.size()),
                true,
                true);
    }
    if (n_prompt_tokens <= 0) {
        return -2;
    }
    tokens.resize(n_prompt_tokens);

    if (n_prompt_tokens >= n_ctx - 16) {
        int keep = n_ctx - 64;
        if (keep < 64) keep = 64;
        tokens.erase(tokens.begin(), tokens.end() - keep);
        n_prompt_tokens = static_cast<int>(tokens.size());
    }

    llama_batch batch = llama_batch_init(512, 0, 1);
    int n_past = 0;

    for (int i = 0; i < n_prompt_tokens; i += 512) {
        if (g_engine.cancel_requested.load()) {
            llama_batch_free(batch);
            return 0;
        }
        int chunk = std::min(512, n_prompt_tokens - i);
        batch.n_tokens = chunk;
        for (int j = 0; j < chunk; ++j) {
            batch.token[j] = tokens[i + j];
            batch.pos[j] = n_past + j;
            batch.n_seq_id[j] = 1;
            batch.seq_id[j][0] = 0;
            batch.logits[j] = (i + j == n_prompt_tokens - 1) ? 1 : 0;
        }
        if (llama_decode(g_engine.ctx, batch) != 0) {
            LOGE("llama_decode failed during prefill");
            llama_batch_free(batch);
            return -3;
        }
        n_past += chunk;
    }

    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    llama_sampler * smpl = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(
            llama_vocab_n_tokens(vocab),
            64,
            repeatPenalty,
            freqPenalty,
            presencePenalty));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(topK));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(topP, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_min_p(minP, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
    uint32_t actualSeed = seed < 0 ? LLAMA_DEFAULT_SEED : static_cast<uint32_t>(seed);
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(actualSeed));

    jclass cbClass = env->GetObjectClass(callback);
    jmethodID onTokenMethod = env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)Z");

    int generated = 0;
    const int limit = maxTokens > 0 ? maxTokens : 1024;

    while (generated < limit && n_past < n_ctx - 1) {
        if (g_engine.cancel_requested.load()) {
            break;
        }

        llama_token next_token = llama_sampler_sample(smpl, g_engine.ctx, -1);
        llama_sampler_accept(smpl, next_token);

        if (llama_vocab_is_eog(vocab, next_token)) {
            break;
        }

        std::string piece = token_to_piece(vocab, next_token);
        if (!piece.empty() && onTokenMethod != nullptr) {
            jstring jPiece = env->NewStringUTF(piece.c_str());
            jboolean keepGoing = env->CallBooleanMethod(callback, onTokenMethod, jPiece);
            env->DeleteLocalRef(jPiece);
            if (!keepGoing) {
                break;
            }
        }

        batch.n_tokens = 1;
        batch.token[0] = next_token;
        batch.pos[0] = n_past;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;

        if (llama_decode(g_engine.ctx, batch) != 0) {
            LOGE("llama_decode failed during generation at step %d", generated);
            break;
        }

        n_past += 1;
        generated += 1;
    }

    llama_sampler_free(smpl);
    llama_batch_free(batch);
    return generated;
}

} // extern "C"