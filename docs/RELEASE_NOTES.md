# ARSU Mind v1.5.1 (versionCode 151) — Automatic Silent HTML → PDF

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-v1.5.1.apk
- **Checksum (SHA-256)**: `5d42e950fb1237f3cc2d869e3f619c5471c260130f08af58bf41286cef92c625`
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **In-Place Upgrade**: Install directly **over your existing ARSU Mind** (`v1.5.0` / `v1.4.0` / `v1.2.1` / `v1.1.x` / `v1.0.x`) without uninstalling. All API keys, chats, generated files, and settings are preserved.

## What's New
- **Zero Copy-Paste, Zero Print Dialog Auto HTML → PDF (`AutoHtmlPdfRenderer`)**:
  - Renders HTML/CSS offscreen in a sandboxed headless Android `WebView` (`javaScriptEnabled = false`, `allowFileAccess = false`, HTML sanitized) at 2× crisp resolution.
  - Automatically slices into multi-page A4/Letter `.pdf` written directly to **ARSU Files** via Android's public `PdfDocument` API.
- **Automatic Chat HTML Detection (`HtmlBlockExtractor` + `ChatScreen`)**:
  - Whenever an AI reply contains a raw `<!DOCTYPE html>` / `<html>` document or fenced ```` ```html ```` block, ARSU Mind automatically converts it silently in the background into a real downloadable `.pdf` card right inside chat.
  - The giant wall of raw HTML code is cleanly folded behind a **"View HTML"** toggle so chat stays readable.
- **Document Studio Direct Auto-PDF (`DocumentStudioScreen`)**:
  - Primary button **"Auto PDF Banao (Direct Save)" / "Create PDF Automatically"** saves real `.pdf` straight to ARSU Files with no system Print dialog (System Print remains as an optional secondary button).

## Verification
- **Debug Unit Tests**: **89/89** passed (0 failures, 0 errors, 0 skipped) — includes all 3 new `HtmlBlockExtractorTest` tests.
- **Release Unit Tests**: **89/89** passed (0 failures, 0 errors, 0 skipped).
- **Android Lint**: `lintDebug` & `lintRelease` passed.
- **Builds**: `assembleDebug` & signed R8-minified `assembleRelease` passed.
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.
- **New External Dependencies**: **0**.

## Known Limitations
- No live provider API keys or Android emulator/device are present in this build VM; headless `WebView` → `PdfDocument` pixel output will run directly on your device.
- Because the automatic path uses `WebView.draw(canvas)` → `PdfDocument`, text inside generated PDFs is rasterized (pixel-perfect colors/CSS/Hindi glyphs, non-selectable). Use the secondary **System Print Dialog** button whenever selectable vector PDF text is needed.
