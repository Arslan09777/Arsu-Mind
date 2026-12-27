# ARSU Mind — Release Notes (`v1.0.2`, `versionCode 102`)

Build date: 2026-12-27

## Download
- **Signed Release APK (`24.3 MB`, R8 minified, universal ABIs)**: [ARSU-Mind-1.0.2-102.apk](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.2-102.apk)
- **SHA-256 Checksum File**: [ARSU-Mind-1.0.2-102.apk.sha256](https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.0.2-102.apk.sha256)

## Artifact & Signing Details
- **Package ID**: `app.arsumind.android` (`minSdk 29`, `targetSdk 35`, `compileSdk 35`)
- **Version**: `1.0.2` (`versionCode 102`) — in-place upgrade over `v1.0.1` (`101`) / `v1.0.0` (`100`)
- **APK Size**: `24,279,331` bytes
- **APK SHA-256**: `462e10de00e6549a852e4497889e367b728594497715db03efeda134d80c5747`
- **Signing Scheme**: APK Signature Scheme v3 (`apksigner verify` PASS, RSA 4096-bit)
- **Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (same identity as `v1.0.0` & `v1.0.1`)
- **Database Schema**: `version = 2` (unchanged; zero data reset or destructive migration)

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
