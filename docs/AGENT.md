# ARSU Mind 1.2.0 – chat tools

Agent starts enabled in regular chats. Use the chip next to the free-mode badge to turn it off for the current view. Temporary chats and offline demo sessions do not automatically write files. Manual export still requires the user's action.

## Device checks

1. With a normal new chat, type "/agent" or tap + and Ask Agent. Pick Invoice · PDF + Excel, then send. This sample runs locally without a key. Check the PDF and workbook cards, ₹55,000 subtotal and ₹64,900 total. Download a copy through the system picker, reopen the chat and open both cards. Excel should have two sheets for item lines and invoice details.
2. Ask for an invoice with missing information. When asked for details, send "ok test bana do". Check the sample title. No HTML, code or browser instructions should appear. Try "Isko Word bana do" on the result.
3. Send "/agent gst 500 18". Check the local result ₹590.00. Ask a general question and confirm ordinary streaming still works.
4. With an approved vision model attach a synthetic bill and ask "Is photo ko Excel mein convert karo". Check the extracted table and numeric values against the source. The model may misread quantities. Review before relying on the file.
5. Test invalid model JSON, a mismatched tool, Stop, rotating, navigating away, a full disk, denied image sharing, trash and a phone without a file viewer. Check no success card appears for an invalid generated file.
6. Recheck temporary chat, Agent OFF, locked device and API quota behaviour. Use only authorized test credentials.

## Implementation scope

The app uses a bounded structured JSON tool protocol over existing chat adapters. It does not require a provider-specific function calling API. The app chooses permitted tools from user intent. It validates arguments and can run multiple local exports for a draft. File verification checks PDF page count or Office ZIP parts, not visual correctness. External sending is user initiated. Converting a prior attachment reuses the chat draft, not arbitrary changes made in other apps. No autonomous web browsing, shell or device control.

Build with the included Gradle wrapper and Android SDK 35. Run :app:testDebugUnitTest :app:assembleDebug :app:lintDebug. Keep the signing material out of Git.
