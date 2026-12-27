# ARSU Mind — Release Notes (`v1.0.4`, `versionCode 104`)

Build date: 2026-12-27

## Download
- **Signed Release APK (`24.3 MB`, R8 minified, universal ABIs)**: [ARSU-Mind-1.0.4-104.apk](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.4-104.apk)
- **SHA-256 Checksum File**: [ARSU-Mind-1.0.4-104.apk.sha256](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.4-104.apk.sha256)

## Artifact & Signing Details
- **Package ID**: `app.arsumind.android` (`minSdk 29`, `targetSdk 35`, `compileSdk 35`)
- **Version**: `1.0.4` (`versionCode 104`) — in-place upgrade over `v1.0.3` / `v1.0.2` / `v1.0.1` / `v1.0.0`
- **APK Size**: `24,312,099` bytes
- **APK SHA-256**: `2d7391f876795db1d3733bf9a95b33924750a43c354d7ac1b760042ae2f0fdec`
- **Signing Scheme**: APK Signature Scheme v3 (`apksigner verify` PASS, RSA 4096-bit)
- **Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (same identity as `v1.0.0`–`v1.0.3`)
- **Database Schema**: `version = 2` (unchanged; zero data reset or destructive migration)

## Critical Fixes & Features in `v1.0.4`
- **Fixed: Follow-up message #2 failed with `"No free model available. Check API keys, pricing evidence, and provider consent."`**:
  - **Root cause**: On turn #1 (`historyMessages.isEmpty()`), `includesContextHistory` was `false`, so OpenRouter replied normally (`liquid/lfm-3-1.7b:free · Verified free · 5.2 s`). On turn #2 (`historyMessages.isNotEmpty()`), `CostPolicyGate.evaluate()` blocked every candidate with `MISSING_CONTEXT_CONSENT` because `allowContext = false` on the provider, and `ChatViewModel` surfaced a generic error instead of requesting consent or explaining the exact reason.
  - **Fix**:
    - Added **1-tap Context / Text Consent dialog** directly in Chat (`Allow & send` / `Allow karke bhejo`) in both Smart Auto and Manual modes — persists consent to SQLCipher and immediately sends the follow-up message.
    - Diagnoses and displays the exact `CostPolicyGate` denial reason when no route is eligible (rate-limit cooldown countdown, expired >24h pricing evidence, Smart Auto OFF, limited-free without hard stop, missing vision support).
- **Multi-turn compatibility across all providers (`OpenRouter`, `Gemini`, `Groq`, `NVIDIA NIM`, `DeepSeek`, `Custom HTTPS`)**:
  - Filters blank/failed assistant messages out of `historyMessages`.
  - Normalizes consecutive same-role text messages in both `OpenAiCompatibleAdapter` and `GeminiAdapter` (and drops leading `model` turns in Gemini) to avoid HTTP 400 errors on strict chat templates.
  - Keeps sticky `currentRouteKey` continuity across continuous Smart Auto turns.
- **Real On-Device PDF & Excel (`.csv`) Export**:
  - Added `DocumentExporter` (`android.graphics.pdf.PdfDocument` multi-page A4 PDF + RFC-4180 Excel-compatible `.csv` with UTF-8 BOM for Hindi/Hinglish/₹ characters) shared cleanly via `FileProvider` on `Dispatchers.IO`.
  - Available in every AI message overflow menu (`⋮`), plus automatic quick **Export Excel (.csv)** / **Export PDF** pills whenever an AI reply contains a Markdown table.
- **1-Tap Search UI**:
  - Added Search icon button directly in `ChatScreen` top bar opening full-text title & message search (`HistorySearchScreen`).

## Verification
- `:app:testDebugUnitTest` — **43/43 PASS** (including 5 new `MultiTurnAndExportTest` tests)
- `:app:testReleaseUnitTest` — **43/43 PASS**
- `:app:lintRelease` — **PASS (0 errors)**
- `apksigner verify --verbose --print-certs` — **PASS** (v3, RSA 4096-bit, matching cert SHA-256)
- **64-bit 16 KB ELF alignment** — **PASS** (`16384` bytes across all 6 `.so` libs)

## Known Limitations
- Live web search is intentionally NOT faked (Strict Free Mode continues blocking OpenRouter's paid `web_search` extra to prevent charges).
- `OPENROUTER_TEST_API_KEY` is unset and no emulator/device is attached in this VM; multi-provider live testing (Gemini/Groq/NVIDIA/DeepSeek) and on-device PDF/CSV share sheet verification remain for owner device testing.

---

# Previous Release (`v1.0.3`, `versionCode 103`)
- **APK**: [ARSU-Mind-1.0.3-103.apk](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.3-103.apk)
- **APK SHA-256**: `b46825ac5a4ca943c9faf0959dfbb818f8e700e71d2ec1809121d612ad6bed54`

## Critical Bug Fix in `v1.0.3`
- **Fixed: `NetworkOnMainThreadException` when sending chat messages (`openrouter/free`, Gemini, Groq, NVIDIA NIM, DeepSeek, Custom HTTPS)**:
  - **Root cause**: `OpenAiCompatibleAdapter.streamChat()` and `GeminiAdapter.streamChat()` used `callbackFlow { ... }` without `.flowOn(Dispatchers.IO)` and executed blocking `call.execute()`, SSE stream reading (`SseParser.parseStream`), and attachment decryption/encoding directly on the collector's dispatcher (`viewModelScope` / Android Main Thread). Blocking inside `callbackFlow` also delayed `awaitClose` cancellation registration.
  - **Fix**:
    - Wrapped `streamChat()` in both `OpenAiCompatibleAdapter` and `GeminiAdapter` with `launch(Dispatchers.IO)` + immediate `awaitClose { callRef.get()?.cancel(); cancel(...); worker.cancel() }` + `.buffer(Channel.UNLIMITED).flowOn(Dispatchers.IO)`.
    - Explicitly rethrew `CancellationException` across `streamChat`, `listModels`, and `verifyOpenRouterKey` so coroutine cancellation is never swallowed.
    - Moved remaining main-thread I/O (`vault.readSecret`, `importAndEncryptImage`, `deleteRef`, `clearTempAttachments`) onto `Dispatchers.IO` in `ChatViewModel`.
    - Added `ApiErrorKind.INTERNAL_ERROR` and updated `ErrorNormalizer` / `ChatViewModel` so internal exceptions, auth errors, rate limits, offline/timeout, and server errors are clearly labeled instead of displaying `"Blocked"` / `"Block kiya gaya"`.
    - Fixed `retryMessage()` duplicating the user prompt bubble (`hello` twice) by reusing the existing user message and replacing the failed assistant message in place (and guarding against double-tap while streaming).
    - Enabled `StrictMode.ThreadPolicy` network detection (`detectNetwork().penaltyLog().penaltyDeathOnNetwork()`) in debug builds (`BuildConfig.DEBUG`) — never disabled or bypassed with `permitAll()`.
    - Verified `OPENROUTER_TEST_API_KEY` absent in build VM; no `permitAll()` or `GlobalScope` anywhere in `app/src/main`.

## Verification
- `:app:testDebugUnitTest` — **38/38 PASS** (including 6 new `NetworkThreadingRegressionTest` tests)
- `:app:testReleaseUnitTest` — **38/38 PASS**
- `:app:lintRelease` — **PASS (0 errors)**
- `apksigner verify --verbose --print-certs` — **PASS** (v3, RSA 4096-bit, matching cert SHA-256)
- **64-bit 16 KB ELF alignment** — **PASS** (`16384` bytes across all 6 `.so` libs)

## Known Limitations
- `OPENROUTER_TEST_API_KEY` was not set in the build environment, and no Android emulator/physical device is attached in this VM; live authenticated streaming and Android instrumentation test execution remain for device verification (install **over `v1.0.2`** without uninstalling).

---

# Previous Release (`v1.0.2`, `versionCode 102`)
- **APK**: [ARSU-Mind-1.0.2-102.apk](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.2-102.apk)
- **APK SHA-256**: `462e10de00e6549a852e4497889e367b728594497715db03efeda134d80c5747`

## Critical Bug Fix in `v1.0.2`
- **Fixed: "API key saved securely." shown, but key disappeared & no models appeared**:
  - **Root cause**: Room DAOs (`Daos.kt`) used `@Insert(onConflict = OnConflictStrategy.REPLACE)` with `PRAGMA foreign_keys = ON` and `ON DELETE CASCADE`. In SQLite, `INSERT OR REPLACE` executes `DELETE` + `INSERT`. When saving a key with synced models, `persistDiscoveredModels()` called `providerDao().upsert(prov.copy(lastModelsSyncMillis = now))` right after inserting the credential and models — deleting the parent `providers` row and cascading delete to the just-saved `credentials` AND `models` rows while still returning `SaveKeyResult.Saved`. The same issue affected `updateProviderConsent`, `ChatDao.upsert`, and `MessageDao.upsert` (risking chat messages/attachments on updates).
  - **Fix**:
    - Replaced `OnConflictStrategy.REPLACE` with Room `@Upsert` (`EntityUpsertionAdapter`: `INSERT` + `UPDATE`, zero `DELETE`) across all 9 DAOs.
    - Added targeted `@Query("UPDATE ...")` methods (`updateLastSync`, `updateConsent`, `setEnabled`, `updateTestStatus`, `updateRoute`, `touchUpdatedAt`) and `insertIgnore` for startup provider seeding.
    - Wrapped provider + credential + model persistence in `db.withTransaction { ... }`, rotated `vaultRef` on key replacement (old secret deleted only *after* DB commit & readback), and added defensive credential readback verification so `Saved` can never be reported unless the row actually exists in SQLCipher.
    - Auto-syncs models in the background (non-destructively) when saving an enabled untested key so models populate automatically even if the user taps **Save API Key** before **Test Connection**.
    - Improved `ModelsScreen` empty state with an explicit **Refresh** action when keys exist but models are not yet synced, and localized the saved-key snackbar (`key_saved_success`).

## Verification
- `:app:testDebugUnitTest` — **32/32 PASS** (including 3 new regression tests in `ApiKeyRegressionTest`)
- `:app:testReleaseUnitTest` — **32/32 PASS**
- `:app:lintRelease` — **PASS (0 errors)**
- KSP generated release DAOs — **0** `INSERT OR REPLACE` statements on entity tables (only Room `room_master_table`)
- SQLite `PRAGMA foreign_keys = ON` verification — old `INSERT OR REPLACE` wiped `creds=0, models=0`; new `UPDATE` preserves `creds=1, models=1`
- `apksigner verify --verbose --print-certs` — **PASS** (v3, RSA 4096-bit, matching cert SHA-256)
- **64-bit 16 KB ELF alignment** — **PASS** (`16384` bytes across all 6 `.so` libs)

## Known Limitations
- `OPENROUTER_TEST_API_KEY` was not set in the build environment; authenticated OpenRouter generation was verified via `MockWebServer` integration tests, and the public `/models` endpoint schema was inspected live during `v1.0.1`.
- Physical Android device install verification remains with the owner (install **over `v1.0.1`** without uninstalling).

---

# Previous Release (`v1.0.1`, `versionCode 101`)

## Download
- [ARSU-Mind-1.0.1-101.apk](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.1-101.apk)
- SHA-256: `b5c05a222a71f4939b9a81436a8990a8065ecd9d17c9cdf80dc6f7c45a7535ca`

## Fixes in `v1.0.1`
- Separated **Test Connection** (in-memory only, never modifies/saves/deletes existing keys) from **Save API Key** in both Setup Wizard and API Keys Add/Edit dialog.
- Added lifecycle-aware `ApiKeysViewModel` with per-provider drafts so keys survive provider switching, failed tests, network/server/rate-limit errors, recompositions, and screen rotation.
- Added stale-response sequence guards, duplicate simultaneous request prevention, and SHA-256 `keyFingerprint` duplicate detection (`MIGRATION_1_2`, schema `2.json`).
- Keystore hardening (`@Synchronized`, `.commit()`, `VaultReadResult`) and OpenRouter/Gemini adapter hardening.
- `ViewModelProvider` for `ChatViewModel` & `ApiKeysViewModel`, cold-start-only `enforceInitialLock`, `rememberSaveable` filters/routes, `chatLoadSeq` & `turnId` race guards.
