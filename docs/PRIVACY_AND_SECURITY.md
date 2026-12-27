# ARSU Mind — Privacy, Security & Backup Guide

## Data Storage & Encryption
- **Database**: Room (`exportSchema = true`, destructive migration fallback **disabled**) backed by **SQLCipher 4.10.0**.
- **Keystore Wrapping**: A non-exportable 256-bit AES-GCM key inside `AndroidKeyStore` wraps the random 32-byte database passphrase and encrypts every saved API key individually (fresh random IV per encryption).
- **Attachments**: Imported photos are downscaled locally and stored encrypted inside app-private storage. Coil disk caching is disabled so decrypted thumbnails are not written to shared caches.
- **Preferences**: Jetpack DataStore holds only non-sensitive UI state (`language`, `themeMode`, `appLockEnabled`, `screenshotProtection`). **Strict Free Mode** is NOT persisted OFF and resets to **ON** on every cold launch.
- **Cloud Backup**: `android:allowBackup="false"` plus restrictive `data_extraction_rules.xml` and `full_backup_content.xml` exclude all databases, keys, prefs, and caches from Android automated backup / device transfer.

## Network & Cost Safety
- **HTTPS Only**: `network_security_config.xml` sets `cleartextTrafficPermitted="false"`.
- **No Redirect Forwarding**: OkHttp disables automatic HTTP/SSL redirects so credentials are never forwarded across hosts.
- **No Implicit Retries**: `retryOnConnectionFailure(false)`; retries/fallbacks occur only in the domain layer after re-checking `CostPolicyGate`.
- **Single Cost Gate**: Every chat send, retry, continue, and alternate reply runs through `CostPolicyGate` immediately before attaching the API key.
- **Permissions**: Only `INTERNET`, `ACCESS_NETWORK_STATE`, and `USE_BIOMETRIC`. Photos use Android Photo Picker / scoped `FileProvider`.

## Temporary Chats
- Held strictly in RAM — never saved to SQLCipher, History, or Trash.
- Ephemeral photos live in temporary cache and are wiped when leaving/discarding the chat and on app startup.

## Encrypted Manual Backup & Restore (`.arsubak`)
- Format: `ARSUBAK1` header + version (`1`) + PBKDF2-HMAC-SHA256 (`210,000` iterations, random 16-byte salt) + AES-256-GCM (random 12-byte nonce, full header bound as AAD).
- **Never exports**: API keys, temporary chats, or Android Keystore secrets.
- **Restore**: Verified inside a staging step first. Wrong passphrase or any modified byte leaves existing local data completely untouched. Supports Merge or Replace preview.
- On a new phone, re-enter provider API keys manually.

## Log Redaction
- `LogRedactor` strips `Authorization: Bearer ...`, `x-goog-api-key`, query parameters (`?key=`, `?api_key=`), and provider key prefixes (`sk-`, `gsk_`, `nvapi-`, `AIza`, `or-v1-`) from diagnostics and error messages.
