# ARSU Mind v1.1.3 (versionCode 113) — Document Studio & Performance

## Download
- **Direct APK Download**: https://github.com/Arslan09777/Arsu-Mind/raw/refs/heads/releases/ARSU-Mind-v1.1.3.apk
- **Checksum (SHA-256)**: `666986d0d293025610a7fc789bf3a4d51fde02f8390eab301b6b22386226c746`
- **Package ID**: `app.arsumind.android`
- **Signing Certificate SHA-256**: `8107f93dba92277389483603476435c1c597bf705f2af2633fd5e97ca2c18705` (RSA 4096-bit, APK Signature Scheme v3)

> **In-Place Upgrade**: Install directly **over v1.1.2 / v1.1.1 / v1.1.0 / v1.0.4** without uninstalling. All saved API keys, chats, settings, generated files, and model preferences are preserved.

## Integrated Branch
- Source branch: `codex/document-studio-performance` (`e3c9714155372643ff077824e64b5bca85d982b8`)
- Checkpoint tag before integration: `checkpoint-v1.1.2-pre-codex` (`5e82388`)

## What Was Fixed During Integration
1. **`ReportPdf.kt:140` Compile Error (fixed CI failure from run `52093446334`)**: `android.graphics.pdf.PdfDocument` does not implement `Closeable`, so `PdfDocument().use { ... }` failed to compile. Replaced with `try { ... } finally { pdf.close() }` and guarded `doc.finishPage(page)` with `::page.isInitialized`.
2. **`.github/workflows/android-verify.yml`**: Expanded triggers to `main`, `codex/document-studio-performance`, `integrate/**`, pull requests to `main`, and `workflow_dispatch`.

## Key Improvements in v1.1.3
- **Document Studio (`ReportPdf`, `DocumentLayout`, `DocumentBrief`, `BillDraft`)**:
  - Measured PDF table rendering with automatic page breaks and landscape support for wide (>5 column) tables.
  - Editable Word (`.docx`) tables and clean formatting (no boilerplate footer dump).
  - Multi-sheet Excel (`.xlsx`) workbooks preserving all sheets, live formulas, leading zeros (phone numbers), and percentages, with no duplicate totals.
  - PowerPoint (`.pptx`) slide pagination that preserves every word without overflow.
  - Offline Invoice & Quotation forms in `ToolsScreen` (exact `BigDecimal` math: e.g. `₹50,000 + ₹5,000 = ₹55,000 + 18% GST ₹9,900 = ₹64,900`).
  - Bilingual document review & editing before export.
- **Performance & Model Testing**:
  - Chat route ranking moved off the UI thread.
  - Corrected model testing counters and streamlined model/file processing.

## Verification
- **Debug Unit Tests**: **64/64** passed (0 failures, 0 errors, 0 skipped) — includes all 6 `StudioTest` tests (`allSheetsAndTotals`, `noDuplicateTotal`, `noInstructionDump`, `invoiceMath`, `paginateLongSlidesWithoutDroppingWords`, `tablesAreEditable`).
- **Release Unit Tests**: **64/64** passed (0 failures, 0 errors, 0 skipped).
- **Android Lint**: `lintDebug` and `lintRelease` passed.
- **Builds**: `assembleDebug` and signed R8-minified `assembleRelease` passed.
- **Package & Version (`aapt2`)**: `app.arsumind.android`, `versionCode=113`, `versionName=1.1.3`, `minSdk=29`, `targetSdk=35`.
- **Signature (`apksigner`)**: Verified (v3, RSA 4096-bit, cert SHA-256 matches v1.1.2).
- **64-bit ELF Alignment**: 6/6 `.so` libraries 16 KB aligned.

## Known Limitations
- No provider API keys are configured in this VM and no physical device/emulator is attached. All testing ran via unit tests & MockWebServer; live inference testing runs on your device inside **Model Testing** using your saved keys.
