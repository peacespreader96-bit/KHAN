# KHAN AI — Testing & Verification Report

## 1. Environment Transparency Statement
This repository was authored and statically verified in an offline Linux environment **without** Android SDK, Android NDK, or physical Android test devices. In strict compliance with engineering accuracy:
- **No APK build is claimed as already compiled.** Compile and download the Debug/Release APKs via the included GitHub Actions workflows.
- **No physical device benchmarks are fabricated.** Record actual cold start, TTFT, tokens/sec, peak RAM, and thermal measurements in the table below after installing the CI-built APK on physical hardware.

## 2. Automated JVM Unit Tests Included (`app/src/test/`)
Executed automatically by GitHub Actions (`gradle testDebugUnitTest`):
1. `CalculatorToolTest` — Operator precedence, parentheses, exponentiation, and `sqrt()`.
2. `ReasoningParserTest` — `<think>...</think>` separation, non-fabrication on standard models, reasoning model name detection.
3. `LocalRagRetrieverTest` — TF-IDF/BM25 chunk ranking and page-number citation accuracy.
4. `ZipModelImporterTest` — Zip-Slip path traversal blocking, Diffusers conversion flagging, MNN package validation.
5. `PerformanceProfileTest` — Target device tier classification (Xiaomi Pad 6, OPPO Reno 6 5G, Redmi Note 10 Pro Max) and thermal/RAM parameter clamping.

## 3. Physical Device Benchmark Matrix (To Be Populated After APK Install)

| Metric | OPPO Reno 6 5G (Dimensity 900) | Xiaomi Pad 6 (SD 870) | Redmi Note 10 Pro Max (SD 732G) |
|---|---|---|---|
| Cold Startup Time (ms) | _Pending device test_ | _Pending device test_ | _Pending device test_ |
| Model Load Time (3B Q4_K_M) | _Pending device test_ | _Pending device test_ | _Pending device test_ |
| Time-to-First-Token (ms) | _Pending device test_ | _Pending device test_ | _Pending device test_ |
| Generation Speed (tok/s) | _Pending device test_ | _Pending device test_ | _Pending device test_ |
| Peak RAM (MB) | _Pending device test_ | _Pending device test_ | _Pending device test_ |
| 15-Min Thermal Behavior | _Pending device test_ | _Pending device test_ | _Pending device test_ |
| Crash-Free Sessions | _Pending device test_ | _Pending device test_ | _Pending device test_ |
