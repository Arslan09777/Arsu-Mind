# ARSU Mind v1.1.0 (versionCode 110)

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-1.1.0-110.apk
- **Checksum (SHA-256)**: `a997e4e4fd2c8364c6bdfc20fa1a3c624517e889279cb2a960d64b671d857682`
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)
- **Size**: ~24 MB

> **In-Place Upgrade**: Install directly **over v1.0.4** without uninstalling. All saved API keys, chats, settings, and model preferences are preserved via non-destructive Room `MIGRATION_2_3`.

## Root Cause Fix: NVIDIA NIM Locked Models
Previously, `OpenAiCompatibleAdapter` classified `ProviderType.NVIDIA_NIM` as `CostStatus.LIMITED_FREE` with `hardStopVerified = false`, and `CostPolicyGate` unconditionally rejected every such model with `"Limited free tier lacks verified hard stop."` (including `nvidia/nemotron-3.5-super-vl-120b-a12b`).

### What Changed
- Added configurable **`ModelAccessPolicy`** (11 toggles) inside **Models -> Access Policy** (Free, Limited Free, NVIDIA NIM, Developer APIs, Auto Discovery, Auto Testing, Working Only, Allow Paid, Allow Paid Fallback, Allow Unknown Cost, Selected-Only).
- Added **`userApprovedLimitedFree`** per-model and per-provider unlock with a clear **Review Access** dialog explaining limited free quotas without removing billing protections.
- Strict Free Mode remains **ON by default**; paid models and paid fallback stay **OFF**.

## Highlights
- **14 Provider Support**: NVIDIA NIM, OpenRouter, Google Gemini, Groq, DeepSeek, Cerebras, Mistral AI, Hugging Face, GitHub Models, Together AI, OpenAI, Anthropic Claude (new dedicated adapter), Ollama, and Custom OpenAI-compatible APIs.
- **Model Health Testing Engine (`ModelHealthTester`)**: Controlled queue (1 concurrent request per provider, `"Reply only with OK."`, `maxOutputTokens = 32`, pauses on `401`/`429`/offline, pause/resume/cancel).
- **15 Capability Categories**: Automatically excludes embedding, reranking, moderation, STT, TTS, image-gen, and video models from the normal chat selector.
- **5-Tab Models Manager**: My Models, All, Favs, Hidden, and Unavailable, with pin/favorite/hide/restore/retest actions and live test progress banner.
- **Upgraded Smart Auto Routing**: Scores vision, structured output/Excel, coding, reasoning, long context, pinned/favorite models, and respects `allowPaidModels` / `allowPaidFallback`.
- **ARSU Tools & Productivity Engine (Zero External Dependencies)**:
  - Pure-Kotlin OpenXML **`XlsxGenerator`** (multiple sheets, styled headers, freeze pane, live `SUM`/`*` formulas, INR formatting, GST columns, formula-injection sanitization, leading-zero preservation, reader).
  - Pure-Kotlin OpenXML **`DocxGenerator`** & **`PptxGenerator`**.
  - Exact `BigDecimal` **`FinanceCalculator`** (line total, discount, CGST/SGST GST, profit/margin, column stats with normalized duplicate & missing detection).
  - EN + Hinglish **`ToolRouter`** & **`ToolRegistry`** (12 registered tools).
  - **`ARSU Files`** (`FilesScreen`) with Room-backed `generated_files` versioning, categories, search, favourites, trash, and `FileProvider` open/share.
  - **`ARSU Tools`** (`ToolsScreen`) with GST/discount calculator, Excel templates, and quick PDF/DOCX/PPTX generators.

## Verification
- **Debug Unit Tests**: 51/51 passed (0 failures, 0 errors, 0 skipped).
- **Release Unit Tests**: 51/51 passed (0 failures, 0 errors, 0 skipped).
- **Android Lint (`lintRelease`)**: Passed.
- **APK Signature (`apksigner`)**: Verified (v3, RSA 4096-bit, cert SHA-256 matches v1.0.4).
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.

## Known Limitations / Not Live-Tested in Build Environment
- Provider API keys (`OPENROUTER_TEST_API_KEY`, NVIDIA, Gemini, Groq, etc.) are not present in the build VM, and no physical device/emulator is attached. All network/provider tests ran via unit tests & MockWebServer; real on-device testing uses your saved API keys inside the app.
- On-device OCR (ML Kit), live web scraping, and full visual in-app editing of generated DOCX/PPTX/XLSX files are not bundled in this zero-dependency release.
