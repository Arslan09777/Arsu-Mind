# ARSU Mind v1.1.2 (versionCode 112) — Model Testing System & Optimization

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.1.2-112.apk
- **Checksum (SHA-256)**: `3dbe42a85ddfcea48f8c9a86e3bc05b9ee7a368b20ec86c2cb0d3416dd9288fd`
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **In-Place Upgrade**: Install directly **over v1.1.1 / v1.1.0 / v1.0.4** without uninstalling. All saved API keys, chats, settings, and model preferences are preserved.

## Root Causes Fixed
1. **Testing Cancelled on Navigation**: `ModelHealthTester.runQueue(...)` was previously launched inside Compose's `rememberCoroutineScope()`, so navigating away from `ModelsScreen` / `ApiKeysScreen` cancelled testing mid-run. Fixed with an app-level `CoroutineScope(SupervisorJob() + Dispatchers.IO)`.
2. **Missing Duplicate-Job Guard & Cancel Wiring**: `activeJob` was never assigned and double-tapping could spawn overlapping queues. Fixed with `AtomicBoolean` + stored `activeJob`.
3. **No Dedicated Model Testing Dashboard**: Added **Model Testing** (`Icons.Rounded.Science`) directly in the navigation drawer.
4. **Screenshot Notice Clarity**: Localized Hinglish/English chat notices now explain what's blocked and point directly to **Model Testing** or **Review Access**.

## Highlights
- **Dedicated `ModelTestingScreen`**:
  - 3 Testing Modes: **Quick Test** (default, `"Reply with OK"`, `maxOutputTokens = 32`), **Standard Test**, **Full Capability** (JSON structured output check).
  - Real-time progress bar, current model name, average latency, and estimated request count before bulk testing.
  - Real actions: **Start Testing**, **Test Untested**, **Retest Working**, **Retry Failed**, **Pause / Resume / Stop**, **Keep Working Only**, **Refresh Models**, **Test Provider**, individual **Test**, and **View Test History**.
  - Expandable provider-wise cards with actual measured counts: `discovered · eligible · working · failed · rate-limited · untested · unsupported · paid excluded · avg ms · last tested`.
- **Safe Temp Cache Manager (`CacheManager`)**: Displays real cache size and clears **only** `cacheDir` / `externalCacheDir` inside **Settings → Storage**, never touching chats, API keys, or generated files.
- **Working Models Only Preserved**: Chat selector & Smart Auto continue to show/route strictly verified `WORKING` models (exact dynamic count, Custom API freedom for missing pricing metadata).

## Verification
- **Debug Unit Tests**: 58/58 passed (0 failures, 0 errors, 0 skipped).
- **Release Unit Tests**: 58/58 passed (0 failures, 0 errors, 0 skipped).
- **Android Lint (`lintRelease`)**: Passed.
- **APK Signature (`apksigner`)**: Verified (v3, RSA 4096-bit, cert SHA-256 matches v1.1.1).
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.

## Known Limitations
- No provider API keys are configured in the build VM and no physical device/emulator is attached. All testing ran via unit tests & MockWebServer; live model testing runs on your device with your saved API keys.
