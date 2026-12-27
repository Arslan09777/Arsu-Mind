# ARSU Mind v1.1.1 (versionCode 111) — Working Models Only

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.1.1-111.apk
- **Checksum (SHA-256)**: `c9a4060cb90f568db43d8c60ec7adecd8e42ccdfc1cde81569957b4929f2c7da`
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **In-Place Upgrade**: Install directly **over v1.1.0 / v1.0.4** without uninstalling. All saved API keys, chats, settings, and model preferences are preserved.

## Working Models Only System
- **Strict Selector Filtering (`ModelSelectorFilter`)**: The normal chat model selector and `My Models` tab display **ONLY verified `WORKING` models** that passed real inference testing. Never shows untested, failed, deprecated, hidden, retired, non-chat, or locked paid models.
- **No Fixed Model Count**: Shows exact dynamic count of working models (5 if 5 work, 15 if 15 work, 30 if 30 work).
- **Real Inference Testing (`ModelHealthTester`)**:
  - Uses minimal prompt `"Reply with OK"` (`maxOutputTokens = 32`), accepts any non-empty valid response.
  - Handles HTTP `402` (excluded from active models), `401` (pauses provider queue), `403`, `404` (`DEPRECATED`, skipped in auto bulk tests), `429` (temporary, respects `Retry-After`), `5xx`/timeout, and offline (pauses without wiping statuses).
  - Supports configurable testing budget (`maxBudget`).
  - Automatically promotes verified `WORKING` models into `My Models`, and removes failed/deprecated ones.
  - Invalidates outdated health results when an existing credential's API key or endpoint `baseUrl` changes.
  - Successful real chat responses refresh model health records automatically.
- **Custom API Freedom**: User-managed Custom APIs are **never** blocked purely for missing/`UNKNOWN` pricing metadata, while still respecting explicit `PAID` marks when `allowPaidModels = false`.
- **Smart Auto Mode (`SmartAutoRouter`)**: Strictly selects **only verified `WORKING` models**; never picks untested, failed, hidden, retired, or non-chat models.
- **Clean Filters & Actions**:
  - Chat model picker & `ModelsScreen` filters: **All Working**, **Favourites**, **Vision**, **Coding**, **Reasoning**, **Custom**.
  - Added **Retest Failed** and **Clean List** actions.
- **Provider Testing Dashboard (`ApiKeysScreen`)**: Displays actual measured counts inside each credential card (`discovered · eligible · working · failed · temp unavail · remaining`) with **Test Eligible**, **Retest Failed**, **Clean**, and **Pause/Resume** controls.

## Bug Caught by 500-Model Acceptance Test
- Fixed `ModelSelectorFilter.isWorkingEligible` so Custom API models explicitly marked `CostStatus.PAID` stay blocked when `policy.allowPaidModels = false` (while missing/`UNKNOWN` pricing remains allowed).

## Verification
- **Debug Unit Tests**: 55/55 passed (0 failures, 0 errors, 0 skipped), including the 500-model → 15-working acceptance test.
- **Release Unit Tests**: 55/55 passed (0 failures, 0 errors, 0 skipped).
- **Android Lint (`lintRelease`)**: Passed.
- **APK Signature (`apksigner`)**: Verified (v3, RSA 4096-bit, cert SHA-256 matches v1.1.0).
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.

## Known Limitations
- No provider API keys are configured in the build VM and no physical device/emulator is attached. All testing ran via unit tests & MockWebServer; live inference testing runs on your device using your saved keys.
