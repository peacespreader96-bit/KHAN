# KHAN AI — Feature Implementation Checklist

> **Honesty Policy:** Items marked `[x]` are implemented in the repository source code. Items marked `[ ]` require live GitHub Actions execution or physical testing on OPPO Reno 6 5G, Xiaomi Pad 6, and Redmi Note 10 Pro Max.

## Core Architecture & Build Pipeline
- [x] Kotlin + Jetpack Compose (Material 3) + Room + DataStore + Coroutines
- [x] Zero splash screen — opens directly into Chat UI
- [x] Native C++17 / JNI `llama.cpp` (`b4470`) integration (`khan_llama_jni.cpp`)
- [x] GitHub Actions Debug APK workflow (`.github/workflows/build-debug.yml`)
- [x] GitHub Actions Signed Release APK workflow (`.github/workflows/build-release.yml`)
- [ ] First live GitHub Actions APK build verification (pending repo push)

## Hardware & Performance Engineering
- [x] Device detection for Xiaomi Pad 6, OPPO Reno 6 5G, Redmi Note 10 Pro Max, and generic Android
- [x] RAM budget check + `onTrimMemory` automatic unload on critical memory pressure
- [x] `PowerManager` thermal status scaling (API 29+)
- [x] `SPEED`, `BALANCED`, `QUALITY` presets + validated manual controls (no dead toggles)
- [x] Tablet NavigationRail + Split-Pane layout (`>= 720dp` for Xiaomi Pad 6)

## AI Subsystems
- [x] Streaming GGUF chat, Markdown/code blocks, copy, edit/resend, regenerate, export, multi-session history, search
- [x] GGUF Model Manager (SAF streaming import, GGUF magic-byte check, HF API discovery, HTTP Range pause/resume download, delete, RAM compatibility check)
- [x] Vision AI subsystem (gallery picker, OOM-safe downscaling, `mmproj` pairing & validation)
- [x] Image Generation subsystem + safe Zip-Slip-protected ZIP inspector (Diffusers, Safetensors, MNN/QNN structure validation)
- [x] PDF & File Intelligence (PDF via PDFBox-Android, DOCX via streaming XML, TXT/CSV/JSON/MD/code + local BM25/TF-IDF RAG with page citations)
- [x] Tools Engine (offline-safe Web Search, Webpage Reader, Safe Calculator, DateTime, Local Doc Search)
- [x] Reasoning `<think>` tag parser & collapsible UI (without fabricating traces)
- [x] Voice Engine (Android native offline-preferred STT + TTS)

## Physical Hardware Verification
- [ ] Physical benchmark & soak test on OPPO Reno 6 5G (Dimensity 900)
- [ ] Physical benchmark & soak test on Xiaomi Pad 6 (Snapdragon 870)
- [ ] Physical benchmark & soak test on Redmi Note 10 Pro Max (Snapdragon 732G)
