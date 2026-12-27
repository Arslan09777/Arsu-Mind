package app.arsumind.android.core.tools

import android.content.Context
import app.arsumind.android.core.security.KeystoreVault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WebSearchConfig(
    val preferredProvider: SearchProvider = SearchProvider.AUTO,
    val defaultMode: WebSearchMode = WebSearchMode.AUTO,
    val readPagesEnabled: Boolean = true,
    val hasTavilyKey: Boolean = false,
    val hasBraveKey: Boolean = false,
    val hasSerperKey: Boolean = false
)

/**
 * Persists web search preferences in SharedPreferences and stores API keys
 * strictly encrypted inside [KeystoreVault] — zero DB schema change required.
 */
class WebSearchSettings(
    context: Context,
    private val vault: KeystoreVault
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<WebSearchConfig> = _config.asStateFlow()

    fun setPreferredProvider(provider: SearchProvider) {
        prefs.edit().putString(KEY_PROVIDER, provider.id).apply()
        _config.value = loadConfig()
    }

    fun setDefaultMode(mode: WebSearchMode) {
        prefs.edit().putString(KEY_MODE, mode.id).apply()
        _config.value = loadConfig()
    }

    fun setReadPagesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_READ_PAGES, enabled).apply()
        _config.value = loadConfig()
    }

    fun saveApiKey(provider: SearchProvider, key: String) {
        require(provider.requiresKey) { "Provider ${provider.label} does not require an API key." }
        val trimmed = key.trim()
        val secretRef = secretRef(provider)
        if (trimmed.isEmpty()) {
            vault.deleteSecret(secretRef)
        } else {
            vault.storeSecret(secretRef, trimmed)
        }
        _config.value = loadConfig()
    }

    fun clearApiKey(provider: SearchProvider) {
        if (!provider.requiresKey) return
        vault.deleteSecret(secretRef(provider))
        _config.value = loadConfig()
    }

    fun readApiKey(provider: SearchProvider): String? =
        if (!provider.requiresKey) null else vault.readSecret(secretRef(provider))

    private fun secretRef(provider: SearchProvider): String = "web_search_${provider.id}"

    private fun loadConfig(): WebSearchConfig = WebSearchConfig(
        preferredProvider = SearchProvider.fromId(prefs.getString(KEY_PROVIDER, SearchProvider.AUTO.id)),
        defaultMode = WebSearchMode.fromId(prefs.getString(KEY_MODE, WebSearchMode.AUTO.id)),
        readPagesEnabled = prefs.getBoolean(KEY_READ_PAGES, true),
        hasTavilyKey = !vault.readSecret(secretRef(SearchProvider.TAVILY)).isNullOrBlank(),
        hasBraveKey = !vault.readSecret(secretRef(SearchProvider.BRAVE)).isNullOrBlank(),
        hasSerperKey = !vault.readSecret(secretRef(SearchProvider.SERPER)).isNullOrBlank()
    )

    companion object {
        private const val PREFS_NAME = "arsu_web_search_prefs"
        private const val KEY_PROVIDER = "preferred_provider"
        private const val KEY_MODE = "default_mode"
        private const val KEY_READ_PAGES = "read_pages_enabled"
    }
}
