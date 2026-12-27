# ARSU Mind

> **Many minds. One chat.** / **Kai AI, ek chat.**

Personal Android client (`app.arsumind.android`) bringing multiple AI providers together under your own API keys, built with Kotlin, Jetpack Compose, Material 3, Room + SQLCipher, and Strict Free Mode.

- **Languages**: English (`EN`) and Hinglish / Roman Hindi (`HINGLISH`) — equal first-launch choice, instant switching preserving draft/chat.
- **Themes**: Midnight dark (default), Light, AMOLED, and System.
- **Providers**: OpenRouter, Google Gemini (native), Groq, NVIDIA NIM, DeepSeek, Custom HTTPS (OpenAI-compatible), plus a clearly labeled Offline Demo.
- **Safety**: Strict Free Mode (default ON, resets ON at launch), single `CostPolicyGate` before secret attachment, explicit per-scope consent (Auto, Text, Context, Images), Android Keystore vault, SQLCipher 4.10.0 encrypted Room DB, BiometricPrompt app lock, `FLAG_SECURE`, HTTPS-only with no redirect forwarding, and portable AES-256-GCM manual backups (`.arsubak`).
- **No subscriptions, no ads, no developer proxy, no forced login.**

## Build Requirements
- JDK 17+ (built and tested with OpenJDK 21)
- Android SDK Platform 35, Build Tools 35.0.0 (`minSdk = 29`, `targetSdk = 35`)
- Gradle Wrapper 8.8 included (`./gradlew`)

## Debug Build & Unit Tests
```bash
./gradlew clean :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Signed Release Build
Release signing requires four environment variables (or Gradle properties) pointing to your private keystore outside the repository. **Debug keystore fallback is intentionally disabled.**

```bash
export ARSU_STORE_FILE="/path/to/private/arsu-mind-release.jks"
export ARSU_STORE_PASSWORD="***"
export ARSU_KEY_ALIAS="arsu-mind-release"
export ARSU_KEY_PASSWORD="***"

./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
sha256sum app/build/outputs/apk/release/app-release.apk
```

## Repository Layout
- `design/branding/` — SVG logo marks (`arsu_mark.svg`, `arsu_wordmark_dark.svg`, `arsu_wordmark_light.svg`) and `arsu_icon_512.png`
- `app/src/main/java/app/arsumind/android/`
  - `app/` — `ArsuMindApplication`, `AppContainer`
  - `core/design/` — color tokens, typography, theme, `ArsuMark`, `MarkdownText`, bilingual `Strings`
  - `core/security/` — `KeystoreVault`, `BackupCrypto`, `HostValidator`, `LogRedactor`, `AppLockManager`
  - `core/network/` — hardened `HttpClientFactory`, UTF-8-safe `SseParser`, `ErrorNormalizer`
  - `data/` — encrypted Room + SQLCipher schema, DAOs, DataStore, encrypted `AttachmentStore`, `ArsuRepository`
  - `domain/` — `CostPolicyGate`, `SmartAutoRouter`, `ContextBudgeter`, `RetryPolicy`, `BackupService`
  - `providers/` — versioned `ProviderAdapter`, `OpenAiCompatibleAdapter`, `GeminiAdapter`, `FakeProviderAdapter`
  - `feature/` — `welcome`, `chat`, `keys`, `models`, `usage`, `history`, `settings`
- `docs/` — [Provider Matrix](docs/PROVIDER_MATRIX.md), [Privacy & Security Guide](docs/PRIVACY_AND_SECURITY.md)

## Disclaimer
ARSU Mind is an independent client. It is not affiliated with OpenRouter, Google, Groq, NVIDIA, or DeepSeek. Cloud requests go directly to the selected provider under their pricing and privacy policies.
