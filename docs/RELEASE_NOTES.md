# ARSU Mind v1.5.2 (versionCode 152) — Bulletproof Auto HTML → PDF & Emulator CI

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-v1.5.2.apk
- **Checksum (SHA-256)**: `e2fa42c06204b5e91e0b9b9b60243c721456a0e89d827536b49fa315a49db5af`
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **In-Place Upgrade**: Install directly **over your existing ARSU Mind** (`v1.5.1` / `v1.5.0` / `v1.4.0` / `v1.2.1` / `v1.1.x` / `v1.0.x`) without uninstalling. All API keys, chats, generated files, and settings are preserved.

## Root Cause Fixed (From Screenshot)
- **Missed ```` ```htm ```` & Truncated HTML**: `HtmlBlockExtractor` previously required exact ```` ```html ```` and closing `</html>` / ```` ``` ```` tags. Replies using ```` ```htm ```` or truncated by `max_tokens` returned `null` and displayed raw HTML instead of auto-converting to PDF.
- **Now Fixed**:
  - Matches ```` ```html ````, ```` ```htm ````, and raw `<!DOCTYPE html>` / `<html>` — **with or without closing tags** (auto-closes `<style>`, `<head>`, `<body>`, `</html>`).
  - Auto-converts on **both `COMPLETE` and `INTERRUPTED`** assistant replies.
  - Adds a **1-tap `PDF Banao` / `Convert to PDF`** backup button right under any detected HTML message.

## Real Android Testing Added
- **In-App Self-Test (`Test Auto-PDF (Self-Test)`)** inside **Document Studio**: Runs extract → real WebView → real `.pdf` → `PdfVisualVerifier` (`PdfRenderer`) on your actual phone and displays exact `PASS` / `FAIL` + page count + KB.
- **GitHub Actions Real Android 13 Emulator Test** (`.github/workflows/android-emulator-test.yml` + `AutoPdfInstrumentedTest.kt`): Boots a real Pixel 6 API 33 emulator on GitHub Actions, renders the truncated ```` ```htm ```` red/white/black document through real Chromium `WebView`, and asserts non-blank PDF pages via `PdfRenderer`.

## Verification
- **Debug Unit Tests**: **90/90** passed (0 failures, 0 errors, 0 skipped).
- **Release Unit Tests**: **90/90** passed (0 failures, 0 errors, 0 skipped).
- **Android Lint**: `lintDebug` & `lintRelease` passed.
- **Builds**: `assembleDebug` & signed R8-minified `assembleRelease` passed.
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.
