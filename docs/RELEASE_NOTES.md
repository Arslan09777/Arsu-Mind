# ARSU Mind — Release Notes (`v1.0.0`, `versionCode 100`)

Build date: 2026-12-27

## Artifact
- **Signed Release APK**: `ARSU-Mind-1.0.0-100.apk` (24 MB, R8 minified + resource-shrunk)
- **Package ID**: `app.arsumind.android` (`minSdk 29`, `targetSdk 35`, `compileSdk 35`)
- **Debug APK**: `app/build/outputs/apk/debug/app-debug.apk` (`app.arsumind.android.debug`)
- **ABIs**: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`
- **APK SHA-256**: `6b5fd8af5e76e522b61f453018aade990f93310c6ad60a6dd559722bb0520c13`
- **Signing Scheme**: APK Signature Scheme v3 (`apksigner verify` PASS)
- **Certificate**: `CN=ARSU Mind, O=ARSU Mind Personal, C=IN` (RSA 4096-bit)
- **Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705`

## Verification Summary
- `:app:testDebugUnitTest` — **17/17 PASS**
- `:app:testReleaseUnitTest` — **17/17 PASS**
- `:app:lintRelease` — **PASS (0 errors)**
- `apksigner verify --verbose --print-certs` — **PASS**
- **16 KB page-size ELF alignment** — **PASS** (`libsqlcipher.so`, `libdatastore_shared_counter.so`, `libandroidx.graphics.path.so` on `arm64-v8a` & `x86_64` all uncompressed and aligned to `0x4000` / 16384 bytes)
- **Room Schema Export**: `app/schemas/app.arsumind.android.data.ArsuDatabase/1.json`

## Pending Live / Device Checks
- Physical phone install, TalkBack walkthrough, 200% font scaling check, and 16 KB Android emulator boot test.
- Live API key checks against OpenRouter, Gemini, Groq, NVIDIA NIM, and DeepSeek (only mock/unit tests were run in this build environment; no owner API keys were used or embedded).
- Back up your signing keystore externally if you plan to ship future in-place updates (`versionCode 101+`).
