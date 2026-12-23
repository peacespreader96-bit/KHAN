# KHAN AI — Local Android Intelligence

**Developer:** Afroz Khan  
**Instagram:** [@ans_afroz_khan](https://instagram.com/ans_afroz_khan)  
**Philosophy:** *Local Intelligence. Maximum Performance. Zero Unnecessary Bloat.*

KHAN AI is a native Android local AI application built with **Kotlin**, **Jetpack Compose (Material 3)**, **C++17 / JNI**, and pinned **llama.cpp (`b4470`)**. It opens directly into the working chat interface with zero splash screen, zero forced accounts, and zero background bloat, and is designed to be maintained and compiled **100% through GitHub and GitHub Actions from an Android phone or tablet**—no PC or Android Studio required.

---

## Target Device Profiles (Auto-Detected at Runtime)

| Device | SoC / GPU | RAM / Storage | Auto-Tuned Profile |
|---|---|---|---|
| **OPPO Reno 6 5G** | MediaTek Dimensity 900 / Mali-G68 MC4 | 8 GB / 128 GB | 4 threads (thermal-scaled), CPU NEON primary, 3072 ctx, 1.5B–4B Q4_K_M recommended |
| **Xiaomi Pad 6** | Qualcomm Snapdragon 870 / Adreno 650 | 8 GB / 256 GB | 6 threads, Tablet NavigationRail + Split-Pane UI, 4096 ctx, 3B–7B Q4_K_M recommended |
| **Redmi Note 10 Pro Max** | Qualcomm Snapdragon 732G / Adreno 618 | 8 GB / 128 GB | 4 threads, CPU NEON primary, 2048 ctx, 1B–3B Q4_K_M recommended |
| **Other Android Devices** | Auto-detected | Auto-detected | Dynamic core count, RAM budget (60% free RAM guard), thermal throttling |

---

## GitHub-Only Build & Install Workflow (No PC Required)

1. **Create a new GitHub repository** on your phone/tablet browser or GitHub mobile app (e.g., `khan-ai`).
2. **Upload all files** from this archive into the repository root (preserving `.github/workflows/`, `app/`, `docs/`, `gradle/`, etc.).
3. **Trigger Debug APK Build:**
   - Every push to `main` (or manual run under **Actions → Build KHAN AI Debug APK → Run workflow**) checks out pinned `llama.cpp` (`b4470`), installs JDK 17, Android SDK 34, NDK `26.3.11579264`, and CMake `3.22.1`, runs JVM unit tests, compiles `libkhan_llama.so` (`arm64-v8a`), and builds `KHAN-AI-debug.apk`.
4. **Download & Install:**
   - Open the completed workflow run → scroll to **Artifacts** → download `KHAN-AI-debug-apk` → unzip and tap `KHAN-AI-debug.apk` on your Android device.

### Signed Release APK (GitHub Secrets)
Never commit `.jks` or passwords. Add these four secrets under **Repository Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64` — Base64-encoded `.jks` keystore file
- `KEYSTORE_PASSWORD` — Keystore password
- `KEY_ALIAS` — Signing key alias
- `KEY_PASSWORD` — Key password

Then trigger **Actions → Build KHAN AI Release APK → Run workflow** (or push a tag like `v1.0.0`).

---

## Architecture Overview
- `app/src/main/cpp/` — `CMakeLists.txt` and `khan_llama_jni.cpp` (pinned `llama.cpp b4470`, real sampler chain, streaming JNI callback, atomic cancellation, KV-cache quantization).
- `hardware/` — `DeviceHardwareDetector.kt` (SoC, RAM, Vulkan/OpenCL, `PowerManager` thermal status) and `PerformanceProfile.kt` (`SPEED`, `BALANCED`, `QUALITY` + parameter clamping).
- `data/local/` — Room (`KhanDatabase`, `ChatDao`, `ModelDao`, `DocumentDao`, `ImageModelDao`) and DataStore (`SettingsRepository`).
- `engine/` — `InferenceEngine`, `ModelManager` (SAF streaming import + Hugging Face GGUF discovery + HTTP Range resumable download), `VisionManager` (`mmproj` validation + downscaling), `ZipModelImporter` + `ImageGenSubsystem`, `DocumentIntelligence` (PDF/DOCX/TXT/CSV/JSON/MD/code + local BM25/TF-IDF RAG with page citations), `ToolsEngine` (offline-safe Calculator, DateTime, Web Search, Webpage Reader), `VoiceEngine` (STT/TTS).
- `ui/` — Dark-first Jetpack Compose Material 3 screens with adaptive tablet layout (`>= 720dp`).

## Third-Party Licenses
- **llama.cpp / ggml** — MIT License (pinned tag `b4470`)
- **AndroidX / Jetpack Compose / Room / DataStore** — Apache 2.0
- **OkHttp** — Apache 2.0
- **PDFBox-Android** — Apache 2.0
