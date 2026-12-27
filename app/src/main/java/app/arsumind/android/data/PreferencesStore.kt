package app.arsumind.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.core.design.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private val Context.arsuDataStore: DataStore<Preferences> by preferencesDataStore(name = "arsu_ui_prefs")

@Serializable
data class SafeSettingsSnapshot(
    val languageId: String,
    val themeModeId: String,
    val screenshotProtection: Boolean,
    val defaultMode: String,
    val reducedMotionHint: Boolean
)

/**
 * Non-sensitive UI preferences stored in Jetpack DataStore.
 * NOTE: Strict Free Mode intentionally resets to ON on every app launch per build plan section 10,
 * so it is held in runtime StateFlow instead of being persisted OFF here.
 */
data class AppPreferences(
    val language: AppLanguage? = null,
    val onboardingComplete: Boolean = false,
    val offlineDemoMode: Boolean = false,
    val setupPendingStep: String? = null,
    val themeMode: ThemeMode = ThemeMode.MIDNIGHT,
    val appLockEnabled: Boolean = false,
    val screenshotProtection: Boolean = false,
    val defaultMode: String = "AUTO",
    val defaultProviderId: String? = null,
    val defaultModelId: String? = null
)

class PreferencesStore(private val context: Context) {
    private val keyLanguage = stringPreferencesKey("app_language")
    private val keyOnboardingDone = booleanPreferencesKey("onboarding_complete")
    private val keyOfflineDemo = booleanPreferencesKey("offline_demo_mode")
    private val keySetupStep = stringPreferencesKey("setup_pending_step")
    private val keyThemeMode = stringPreferencesKey("theme_mode")
    private val keyAppLock = booleanPreferencesKey("app_lock_enabled")
    private val keyScreenshotProtect = booleanPreferencesKey("screenshot_protection")
    private val keyDefaultMode = stringPreferencesKey("default_mode")
    private val keyDefaultProvider = stringPreferencesKey("default_provider")
    private val keyDefaultModel = stringPreferencesKey("default_model")

    val preferencesFlow: Flow<AppPreferences> = context.arsuDataStore.data.map { p ->
        val rawLang = p[keyLanguage]
        AppPreferences(
            language = rawLang?.let { AppLanguage.fromId(it) },
            onboardingComplete = p[keyOnboardingDone] ?: false,
            offlineDemoMode = p[keyOfflineDemo] ?: false,
            setupPendingStep = p[keySetupStep],
            themeMode = ThemeMode.fromId(p[keyThemeMode]),
            appLockEnabled = p[keyAppLock] ?: false,
            screenshotProtection = p[keyScreenshotProtect] ?: false,
            defaultMode = p[keyDefaultMode] ?: "AUTO",
            defaultProviderId = p[keyDefaultProvider],
            defaultModelId = p[keyDefaultModel]
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.arsuDataStore.edit { it[keyLanguage] = language.id }
    }

    suspend fun setOnboardingComplete(complete: Boolean, offlineDemo: Boolean = false) {
        context.arsuDataStore.edit {
            it[keyOnboardingDone] = complete
            it[keyOfflineDemo] = offlineDemo
            if (complete) it.remove(keySetupStep)
        }
    }

    suspend fun setSetupPendingStep(step: String?) {
        context.arsuDataStore.edit {
            if (step == null) it.remove(keySetupStep) else it[keySetupStep] = step
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.arsuDataStore.edit { it[keyThemeMode] = mode.id }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.arsuDataStore.edit { it[keyAppLock] = enabled }
    }

    suspend fun setScreenshotProtection(enabled: Boolean) {
        context.arsuDataStore.edit { it[keyScreenshotProtect] = enabled }
    }

    suspend fun setDefaultRoute(mode: String, providerId: String?, modelId: String?) {
        context.arsuDataStore.edit {
            it[keyDefaultMode] = mode
            if (providerId == null) it.remove(keyDefaultProvider) else it[keyDefaultProvider] = providerId
            if (modelId == null) it.remove(keyDefaultModel) else it[keyDefaultModel] = modelId
        }
    }

    suspend fun applySafeSettings(snapshot: SafeSettingsSnapshot) {
        context.arsuDataStore.edit {
            it[keyLanguage] = snapshot.languageId
            it[keyThemeMode] = snapshot.themeModeId
            it[keyScreenshotProtect] = snapshot.screenshotProtection
            it[keyDefaultMode] = snapshot.defaultMode
        }
    }
}
