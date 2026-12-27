# ARSU Mind — Provider Capability & Verification Matrix

Last reviewed: 2026-12-27 (`v1.0.0`, `versionCode 100`)

| Provider | Base URL | Adapter | Auth Header | Strict Free Default Classification | Vision Support | Tested Scope (this build) |
| --- | --- | --- | --- | --- | --- | --- |
| **OpenRouter** | `https://openrouter.ai/api/v1` | `OpenAiCompatibleAdapter` v1 | `Authorization: Bearer` | `:free` / `openrouter/free` with zero pricing → `VERIFIED_FREE`; paid/extra charges → `PAID`; missing → `UNKNOWN` (blocked). Never sends fallback arrays. | Detected via `architecture.modality` / model ID | Mock-tested (`/models` + `/auth/key` 401 guard, redirect block, SSE). Live key test pending owner device. |
| **Google Gemini** | `https://generativelanguage.googleapis.com/v1beta` | `GeminiAdapter` v1 | `x-goog-api-key` (never query param) | `LIMITED_FREE` (`hardStopVerified=false`) until owner confirms project has no paid billing enabled | `generateContent` + `inlineData` | Static/compile checked. Live key test pending owner device. |
| **Groq** | `https://api.groq.com/openai/v1` | `OpenAiCompatibleAdapter` v1 | `Authorization: Bearer` | `LIMITED_FREE` (`hardStopVerified=false`) until owner confirms free tier | Vision-capable IDs detected | Mock-tested OpenAI-compat SSE + `x-ratelimit-*` headers. Live key test pending owner device. |
| **NVIDIA NIM** | `https://integrate.api.nvidia.com/v1` | `OpenAiCompatibleAdapter` v1 | `Authorization: Bearer` | `LIMITED_FREE` (`hardStopVerified=false`) — trial credits are NEVER labeled always-free | Vision-capable IDs detected | Adapter implemented; live test pending owner device. |
| **DeepSeek** | `https://api.deepseek.com/v1` | `OpenAiCompatibleAdapter` v1 | `Authorization: Bearer` | `UNKNOWN` (blocked under Strict Free without verified free-route evidence) | Text default | Adapter implemented; live test pending owner device. |
| **Custom HTTPS** | User HTTPS URL | `OpenAiCompatibleAdapter` v1 | `Authorization: Bearer` | `UNKNOWN` until explicitly verified; HTTPS-only, blocks private/loopback/metadata IPs & cross-host redirects, detaches secret on host edit | Manual flag | Host validator & redirect block unit-tested. |
| **Local Demo** | `local://demo` | `FakeProviderAdapter` v1 | None | `LOCAL` (zero network traffic, clearly labeled `"Offline demo — not a live AI"`) | Text only | Built-in offline UI exploration only. |

> Note: Mock/unit-test verification is never represented as live provider verification. Provider pricing, quotas, and model IDs can change externally; verify on the provider dashboard before disabling Strict Free mode.
