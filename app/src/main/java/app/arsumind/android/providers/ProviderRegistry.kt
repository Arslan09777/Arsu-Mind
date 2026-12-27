package app.arsumind.android.providers

import app.arsumind.android.domain.ProviderType
import okhttp3.OkHttpClient

class ProviderRegistry(
    client: OkHttpClient,
    private val openAiAdapter: OpenAiCompatibleAdapter = OpenAiCompatibleAdapter(client),
    private val geminiAdapter: GeminiAdapter = GeminiAdapter(client),
    private val anthropicAdapter: AnthropicAdapter = AnthropicAdapter(client),
    private val fakeAdapter: FakeProviderAdapter = FakeProviderAdapter()
) {
    fun adapterFor(type: ProviderType): ProviderAdapter = when (type) {
        ProviderType.GEMINI -> geminiAdapter
        ProviderType.ANTHROPIC -> anthropicAdapter
        ProviderType.FAKE -> fakeAdapter
        ProviderType.OPENROUTER,
        ProviderType.GROQ,
        ProviderType.NVIDIA_NIM,
        ProviderType.DEEPSEEK,
        ProviderType.CEREBRAS,
        ProviderType.MISTRAL,
        ProviderType.HUGGINGFACE,
        ProviderType.GITHUB_MODELS,
        ProviderType.TOGETHER,
        ProviderType.OPENAI,
        ProviderType.OLLAMA,
        ProviderType.CUSTOM -> openAiAdapter
    }

    fun cancelAllForAttempt(attemptId: String) {
        openAiAdapter.cancel(attemptId)
        geminiAdapter.cancel(attemptId)
        anthropicAdapter.cancel(attemptId)
        fakeAdapter.cancel(attemptId)
    }
}
