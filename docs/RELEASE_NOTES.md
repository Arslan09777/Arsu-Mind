# ARSU Mind v1.5.0 (versionCode 150) — Document Studio, HTML/CSS PDF & Specialist Swarm

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-v1.5.0.apk
- **Checksum (SHA-256)**: `5ba3d5f4de042773bccf5a7ad3bd76eb29964efae95ac13a8bd95139d6f2a151`
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **In-Place Upgrade**: Install directly **over your original ARSU Mind** (`v1.4.0` / `v1.2.1` / `v1.1.x` / `v1.0.x`) without uninstalling. All API keys, chats, generated files, and preferences are preserved.

## Implemented (Zero Termux Required)
1. **Dynamic Code-Driven Document Design (`DocumentDesignSpec` + `HtmlDocumentRenderer`)**:
   - Full customizable colors (primary/accent/background/text/card), 6 theme presets (`Modern`, `Corporate`, `Minimal`, `Emerald`, `Sunset`, `Midnight`), font families (`Sans`/`Serif`/`Mono`), font size, page size (`A4`/`Letter`), orientation (`Portrait`/`Landscape`), cover page, page numbers, header, footer, watermark, and inline SVG bar charts.
   - Strict HTML sanitization strips `<script>`, `<iframe>`, event handlers, and `javascript:` URLs.
2. **Designer PDF & HTML Artifacts (`WebViewPdfExporter`)**:
   - Zero-JS sandboxed Android `WebView` → Print / Save-as-PDF for pixel-perfect custom CSS/Flexbox/Unicode output.
   - Saves portable styled `.html` documents inside **ARSU Files**.
3. **PDF Visual Verifier (`PdfVisualVerifier`)**:
   - Uses Android `PdfRenderer` off the main thread to count pages, detect blank output, and produce a downsampled PNG thumbnail for Vision self-repair.
4. **In-App Visual Design & Content Editor (`DocumentStudioScreen`)**:
   - Accessible from the navigation drawer (**Document Studio**).
   - Live color swatches + hex editors, font/page controls, raw HTML/CSS toggle, editable content, Specialist Swarm card, offline Local RAG search bar, and 1-tap exports for Designer PDF / HTML / Excel / Word / PowerPoint.
5. **Multi-Model Specialist Swarm (`SpecialistOrchestrator`)**:
   - Assigns real verified `WORKING` free models across `Planner`, `Vision Reader`, `Coder & Designer`, and `Quality Checker` (distinct second model when available).
6. **Offline Local Knowledge Base (`LocalKnowledgeIndex`)**:
   - Pure-Kotlin keyword/title-weighted RAG search over saved chats and generated files with zero cloud calls.
7. **Safe Android Quick Actions (`AndroidQuickActions`)**:
   - Explicit-confirmation intents for Draft Email, Maps Search, Calendar Event, Open Dialer, and Share (no invasive permissions).

## Verification
- **Debug Unit Tests**: **86/86** passed (0 failures, 0 errors, 0 skipped).
- **Release Unit Tests**: **86/86** passed (0 failures, 0 errors, 0 skipped).
- **Android Lint**: `lintDebug` & `lintRelease` passed.
- **Builds**: `assembleDebug` & signed R8-minified `assembleRelease` passed.
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.
- **New External Dependencies**: **0** (still ~24 MB!).

## Not Included (As Requested)
- Termux `RUN_COMMAND` bridge is intentionally omitted.
- No live provider API keys or Android emulator/device are present in this build VM; all checks ran via unit tests, lint, R8, `aapt2`, and `apksigner`.
