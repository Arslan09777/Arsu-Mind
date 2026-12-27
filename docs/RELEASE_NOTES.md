# ARSU Mind v1.6.0 (versionCode 160) — Fast Streaming, Web Search & Agentic Document Fix

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-v1.6.0.apk
- **Checksum (SHA-256)**: `5028ea5fbd79d255270376cbea28c806858c0080c2c770d4353efe421a481489`
- **Size**: 24 MB
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **In-Place Upgrade**: Install directly **over your existing ARSU Mind** (`v1.5.3` / `v1.5.2` / `v1.5.1` / `v1.5.0` / `v1.4.0` / `v1.2.1` / `v1.1.x` / `v1.0.x`) without uninstalling. All API keys, chats, generated files, and settings are preserved. Zero Room schema changes.

## What's New
### 1. Speed & Smooth Word-by-Word Streaming
- Removed per-chunk encrypted SQLCipher/Room database writes during active streaming (`saveMessage()` previously ran every ~145ms!).
- Added live in-memory streaming overlay (`streamingMessageId` / `streamingContent`) updating every **35ms** (60ms for very long replies) with DB save once at finish/stop/error.
- Agent mode now shows live character progress instead of staying blank until completion.
- `SmartAutoRouter` speed scoring boosted (`scoreSpeed` up to 20 pts) so faster first-token working models are naturally preferred.

### 2. Internet & Research Pack (Zero Backend Server)
- Added `WebSearchEngine` supporting **Tavily**, **Serper (Google)**, **Brave Search**, and **zero-key DuckDuckGo HTML fallback**.
- Added lightweight HTML → readable text excerpt reader for top source URLs (on `Dispatchers.IO`, strict timeouts).
- Added **`Web: Auto / ON / OFF`** toggle pill right in the chat header.
- Added **clickable source citation chips** (`[1] domain.com`) below assistant replies that used web search.
- Added **Web Search & Research** card in **Settings** with optional API keys stored strictly encrypted in Android `KeystoreVault`.

### 3. Agentic PowerPoint / Word / PDF Reliability Fix
- **Fixed `powerpoint` / `presentations` (plural) / `slides` / `deck` / Hindi PPT** detection in `ChatAgent.kt`.
- **Fixed double `advice` blocker** in both `plan()` and `resolve()` where topic words like `"how"` / `"why"` inside `"powerpoint presentation banao ... about how save earth"` previously cancelled file creation!
- **Bulletproofed `ChatAgent.decode()`**:
  - Strips `<think>...</think>` blocks from reasoning models.
  - Extracts fenced ```` ```json ```` or balanced `{...}` anywhere inside the reply.
  - Truncates >80-char titles instead of failing.
  - Falls back cleanly to turning usable Markdown directly into the requested **`.pptx` / `.docx` / `.pdf`** file when a model skips the JSON envelope.
- Added PPTX-specific slide format instructions (`## Slide N: Heading` + concise bullets).

## Preserved & Not Touched
- Audio Pack skipped per request (planned for later).
- Zero old features, API keys, chats, or database migrations removed (`git diff --stat` verified).
- Strict Free Mode default ON, EN + Hinglish support preserved.

## Verification
- **Debug Unit Tests**: **100/100** passed (0 failures, 0 errors, 0 skipped).
- **Release Unit Tests**: **100/100** passed (0 failures, 0 errors, 0 skipped).
- **Android Test Compile**: `:app:compileDebugAndroidTestKotlin` passed.
- **Android Lint**: `lintDebug`, `lintRelease`, `lintVitalRelease` passed.
- **Builds**: `assembleDebug` & signed R8-minified `assembleRelease` passed.
- **64-bit 16 KB ELF Alignment**: **6/6** `.so` libraries aligned.
