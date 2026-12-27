# ARSU Mind v1.4.0 (versionCode 140) — Adaptive Testing, Dynamic Agent & Original App Update

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-v1.4.0.apk
- **Checksum (SHA-256)**: `603e4eecb3892df259d3287d5b15e71c4886123a4f7b21c5aaf04d0207e364cf`
- **Package ID**: `app.arsumind.android` (production ID — **NOT** `.debug`)
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **Seamless In-Place Update**: Install directly **over your original ARSU Mind** (`v1.0.x` / `v1.1.x` / `v1.2.1`) without uninstalling. All saved API keys, chat history, generated files, and preferences are preserved.

## Source Lineage
- Base branch: `integrate/arsu-130` (`597268d22255f8a4026ef39c9bbbbde162239dee`)
- Release branch: `feat/v1.4.0`
- Recovery branch saved: `recovery/pre-v1.4.0` (`ee42c53`)

## Root Causes Discovered & Fixed
1. **Why Debug APK Installed Separately**: `debug` buildType applies `applicationIdSuffix = ".debug"` (`app.arsumind.android.debug`). This `v1.4.0` deliverable is the **signed `release` build** using the original `app.arsumind.android` ID and original `arsu-mind-release.jks` keystore (`8107f93d...`).
2. **Why Model Testing Failed After 8–10 Models**: `ModelHealthTester` used a hardcoded `delay(200)` (~300 req/min), instantly tripping free-tier RPM limits. Fixed with:
   - **`AdaptiveQueuePolicy`**: `5s → 15s → 30s → 60s` exponential backoff with jitter + `Retry-After` priority.
   - **Per-quota-group adaptive pacing** (`750ms` base, doubles on `429`, eases down on `WORKING`).
   - **Persistent `429` cooldowns** written to Room `rateLimitDao` (`RateLimitEntity`).
   - **Preserves previously `WORKING` status** on transient `429` / `5xx`.
   - **Tracks `skippedCount` & `nextRetryMillis`** — unprocessed models are never falsely marked `FAILED`.
3. **Natural-Language Calculations & Sheet Routing (`ChatAgent`)**:
   - Added deterministic `BigDecimal` parsing for EN/Hinglish prompts like `"Calculate 18% GST on 50000"`, `"50,000 par 18% GST"`, and `"10% discount on 2500"`.
   - Added `sheet` to `ChatAgent.format` regex so `"Make an inventory sheet for a garment business."` correctly routes to XLSX (caught by new acceptance test!).

## Verification
- **Debug Unit Tests**: **81/81** passed (0 failures, 0 errors, 0 skipped).
- **Release Unit Tests**: **81/81** passed (0 failures, 0 errors, 0 skipped).
- **Android Lint**: `lintDebug` and `lintRelease` passed.
- **Builds**: `assembleDebug` and signed R8-minified `assembleRelease` passed.
- **Package & Version (`aapt2`)**: `app.arsumind.android`, `versionCode=140`, `versionName=1.4.0`, `minSdk=29`, `targetSdk=35`.
- **Signature (`apksigner`)**: Verified (v3, RSA 4096-bit, cert SHA-256 matches `v1.0.0`–`v1.2.1`).
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.

## Known Limitations
- No provider API keys are configured in this build VM and no physical device/emulator is attached. All tests ran via unit tests & MockWebServer; live inference testing runs on your device inside **Model Testing** using your saved keys.
- Persistent WorkManager scheduling for queued model tests across full process death and external live web-search integrations are not bundled in this release.
