# ARSU Mind — Release Notes (`v1.0.1`, `versionCode 101`)

Build date: 2026-12-27

## Download
- **Signed Release APK (`24 MB`, R8 minified, universal ABIs)**: [ARSU-Mind-1.0.1-101.apk](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.1-101.apk)
- **SHA-256 Checksum File**: [ARSU-Mind-1.0.1-101.apk.sha256](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.1-101.apk.sha256)

## Artifact & Signing Details
- **Package ID**: `app.arsumind.android` (`minSdk 29`, `targetSdk 35`, `compileSdk 35`)
- **Version**: `1.0.1` (`versionCode 101`) — in-place upgrade over `v1.0.0` (`100`)
- **APK SHA-256**: `b5c05a222a71f4939b9a81436a8990a8065ecd9d17c9cdf80dc6f7c45a7535ca`
- **Signing Scheme**: APK Signature Scheme v3 (`apksigner verify` PASS, RSA 4096-bit)
- **Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (same identity as `v1.0.0`)

## Fixes in `v1.0.1`
- **Priority bug fix (API key disappearing on Test)**:
  - Separated **Test Connection** (in-memory only, never modifies/saves/deletes existing keys) from **Save API Key** in both Setup Wizard and API Keys Add/Edit dialog.
  - Added lifecycle-aware `ApiKeysViewModel` with per-provider drafts so keys survive provider switching, failed tests, network/server/rate-limit errors, recompositions, and screen rotation.
  - Fixed Setup Wizard bug where switching providers kept `savedProviderId`/`savedCredId` pointing to the previous provider, causing `saveProviderAndKey` to overwrite the provider and call `vault.deleteSecret()`.
  - Added stale-response sequence guards discarding delayed test responses after editing/switching/canceling, plus duplicate simultaneous request prevention.
  - Added non-reversible SHA-256 `keyFingerprint` duplicate key prevention via non-destructive Room `MIGRATION_1_2` (schema `2.json`).
  - Added distinct test result states: Not Tested, Testing..., Valid, Invalid, Access Denied, Rate Limited, Network Error, Server Error, Authentication Unverified.
- **Keystore hardening**: `@Synchronized` vault ops, durable synchronous `.commit()`, explicit `VaultReadResult` distinguishing missing vs decryption error.
- **Provider & OpenRouter hardening**: Full `/auth/key` status/metadata parsing (`is_free_tier`, `limit_remaining`, 401/403/429/5xx/network), checks all live OpenRouter extra pricing keys (`image`, `image_output`, `image_token`, `audio`, `audio_output`, `request`, `web_search`, `internal_reasoning`, cache fees), blocks negative dynamic pricing (`-1`), checks input-only `architecture.modality` for vision support, prevents emitting `Finish` after `Failure`.
- **App lifecycle & chat stability**: `ViewModelProvider` for `ChatViewModel` & `ApiKeysViewModel`, cold-start-only `enforceInitialLock` (fixes rotation lockout), `rememberSaveable` on navigation/onboarding/history/models filters, `chatLoadSeq` & `turnId` race guards, branch-safe `editUserTurnAndResend` (checks route before deactivating previous branch), empty-response detection, provider selector inside `AddManualModel`, and `try/finally` refresh error handling.

## Verification
- `:app:testDebugUnitTest` — **29/29 PASS** (including 12 new `ApiKeyRegressionTest` tests)
- `:app:testReleaseUnitTest` — **29/29 PASS**
- `:app:lintRelease` — **PASS (0 errors)**
- `apksigner verify --verbose --print-certs` — **PASS**
- **64-bit 16 KB ELF alignment** — **PASS** (`16384` bytes across all 6 `.so` libs)

## Known Limitations
- `OPENROUTER_TEST_API_KEY` was not set in the build environment; authenticated OpenRouter generation was verified via `MockWebServer` integration tests, and the public `/models` endpoint schema (495 models) was inspected live.
- Physical Android device install and live authenticated provider tests remain pending owner device testing.
