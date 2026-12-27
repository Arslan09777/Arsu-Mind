# ARSU Mind v1.5.3 (versionCode 153) — Streaming, Reasoning & Emulator CI Fixes

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-v1.5.3.apk
- **Checksum (SHA-256)**: `108cab680d72ed866ddc70eb43b08564f082acc030b49cecf39e3d4e045fb26c`
- **Size**: 24 MB
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **In-Place Upgrade**: Install directly **over your existing ARSU Mind** (`v1.5.2` / `v1.5.1` / `v1.5.0` / `v1.4.0` / `v1.2.1` / `v1.1.x` / `v1.0.x`) without uninstalling. All API keys, chats, generated files, and settings are preserved.

## Root Causes Fixed (NVIDIA NIM, OpenRouter & Gemini Hanging / Stopping Midway)
1. **Thinking / Reasoning Models Looked Stuck or Blank**:
   - `OpenAiCompatibleAdapter` previously only parsed `delta.content` and ignored `delta.reasoning_content` / `delta.reasoning`.
   - `GeminiAdapter` previously did not separate `thought: true` parts from final answer text.
   - Now both adapters buffer reasoning/thought parts cleanly, emit real answer content as soon as it arrives, and use reasoning output only as a last resort if no separate final text exists.
2. **Aggressive Timeouts Cut Off Cold-Starting Free Models**:
   - Raised `CONNECT_TIMEOUT_SEC` from `15s` → `30s` and `STREAM_IDLE_TIMEOUT_SEC` from `60s` → `120s` for queued free routes and 120B+ models.
   - Raised `ModelHealthTester` token budgets (`128 / 192 / 256`) so thinking models do not exhaust tokens before emitting an answer.
3. **No Non-Streaming Fallback on Empty / Dropped SSE Streams**:
   - Both `OpenAiCompatibleAdapter` (`stream: false`) and `GeminiAdapter` (`:generateContent`) now perform a single non-streaming fallback request if an SSE stream completes empty or drops without emitting answer content.
4. **Fixed-Temperature Reasoning Models Rejected `temperature`**:
   - `OpenAiCompatibleAdapter.buildChatPayload` now omits `temperature` for reasoning model families (`o1`, `o3`, `deepseek-r1`, `r1-`) that reject custom temperature values.
5. **Android 13 Emulator CI Compilation Fix**:
   - Added missing `androidTestImplementation` dependencies (`junit`, `androidx.test.ext:junit:1.2.1`, `androidx.test:runner:1.6.2`) in `app/build.gradle.kts` so `AutoPdfInstrumentedTest` compiles and runs in GitHub Actions Android 13 Emulator CI.

## Verification
- **Debug Unit Tests**: **94/94** passed (0 failures, 0 errors, 0 skipped), including 4 new MockWebServer tests in `StreamReasoningTest.kt`.
- **Release Unit Tests**: **94/94** passed (0 failures, 0 errors, 0 skipped).
- **Android Test Compile**: `:app:compileDebugAndroidTestKotlin` passed.
- **Android Lint**: `lintDebug` & `lintRelease` passed.
- **Builds**: `assembleDebug` & signed R8-minified `assembleRelease` passed.
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.

## Known Limitations
- Live inference against NVIDIA NIM, OpenRouter, and Gemini requires your on-device API keys (none are stored in this VM).
- Local VM has no `/dev/kvm` or Android emulator; real Android 13 WebView rendering verification runs on GitHub Actions CI when `feat/v1.5.3` is pushed.
