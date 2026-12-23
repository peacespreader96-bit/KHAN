# KHAN AI Troubleshooting Guide

## 1. GitHub Actions Build Issues
- **NDK / CMake version mismatch:** `app/build.gradle.kts` pins NDK `26.3.11579264` and CMake `3.22.1`, matching `.github/workflows/build-debug.yml`. If you update one, update both.
- **`llama.cpp` API changes:** The workflow pins `ggerganov/llama.cpp` at tag `b4470`. Do not switch to `master` without verifying `khan_llama_jni.cpp` against updated `llama.h` signatures.

## 2. Model Loading & RAM Errors
- **"Not enough free RAM":** Android's 8 GB RAM devices typically have 2.8–4.2 GB free. Use `Q4_K_M` quantizations (1.5B–4B on Reno 6 / Redmi Note 10 Pro Max; up to 7B on Xiaomi Pad 6), switch to the `SPEED` preset, or set KV cache to `Q4_0`.
- **Invalid GGUF header:** KHAN AI checks the first 4 bytes (`GGUF`) on import. Re-download if the file was corrupted or truncated.

## 3. Vision AI (`mmproj`)
- Text-only GGUF models cannot process images. In **Models**, tap **Pair mmproj** on a compatible vision model (e.g., LLaVA / Qwen2-VL / MiniCPM-V GGUF) and select its matching `mmproj-*.gguf` file.

## 4. Image Generation ZIP Packages
- **Diffusers / Safetensors marked non-executable:** PyTorch Diffusers and FP16 Safetensors weights cannot execute directly inside 8 GB Android RAM without conversion to an Android MNN/QNN runtime package. KHAN AI inspects and validates their directory structure honestly without faking output.
- **Zip-Slip blocked:** Any ZIP containing `../` traversal paths is rejected immediately, and execute permissions are stripped on all extracted files.

## 5. Offline Usage & Web Search
- Local GGUF chat, document RAG, calculator (`/calc`), and date/time (`/time`) work 100% offline.
- Enabling the **Web** chip when offline displays a clear notice without interrupting local inference.
