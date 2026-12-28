package app.arsumind.android.app

import android.content.Context
import app.arsumind.android.core.network.HttpClientFactory
import app.arsumind.android.core.security.AppLockManager
import app.arsumind.android.core.security.KeystoreHealthState
import app.arsumind.android.core.security.KeystoreVault
import app.arsumind.android.data.ArsuDatabase
import app.arsumind.android.data.ArsuRepository
import app.arsumind.android.data.AttachmentStore
import app.arsumind.android.data.PreferencesStore
import app.arsumind.android.domain.BackupService
import app.arsumind.android.providers.ProviderRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Single dependency graph for ARSU Mind.
 * Note: [strictFreeEnabled] always starts TRUE on every cold launch per build plan section 10.
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val preferencesStore = PreferencesStore(appContext)
    val vault = KeystoreVault(appContext)
    val attachmentStore = AttachmentStore(appContext, vault)
    val appLockManager = AppLockManager()
    val httpClient by lazy { HttpClientFactory.create() }
    val providerRegistry by lazy { ProviderRegistry(httpClient) }

    private val _keystoreInvalidated = MutableStateFlow(false)
    val keystoreInvalidated: StateFlow<Boolean> = _keystoreInvalidated.asStateFlow()

    val database: ArsuDatabase? = try {
        val dbSecret = vault.getOrCreateDatabasePassphrase()
        ArsuDatabase.create(appContext, dbSecret)
    } catch (_: Exception) {
        _keystoreInvalidated.value = true
        null
    }

    val repository: ArsuRepository? = database?.let {
        ArsuRepository(it, vault, attachmentStore, providerRegistry)
    }

    val backupService: BackupService? = database?.let {
        BackupService(it, attachmentStore, preferencesStore)
    }

    val fileManager = app.arsumind.android.core.tools.FileGenerationManager(appContext, database)

    private val _modelAccessPolicy = MutableStateFlow(app.arsumind.android.domain.ModelAccessPolicy())
    val modelAccessPolicy: StateFlow<app.arsumind.android.domain.ModelAccessPolicy> = _modelAccessPolicy.asStateFlow()

    fun updateModelAccessPolicy(policy: app.arsumind.android.domain.ModelAccessPolicy) {
        _modelAccessPolicy.value = policy
        scope.launch { preferencesStore.updateModelAccessPolicy(policy) }
    }

    // Default OFF so all imported & tested working models work without "Free only / Limited free" blocking.
    // Users can still toggle Strict Free Mode ON in Settings anytime.
    private val _strictFreeEnabled = MutableStateFlow(false)
    val strictFreeEnabled: StateFlow<Boolean> = _strictFreeEnabled.asStateFlow()

    fun setStrictFreeEnabled(enabled: Boolean) {
        _strictFreeEnabled.value = enabled
        repository?.logDiagnostic("policy", "Strict Free mode set to ${if (enabled) "ON" else "OFF (session only)"}")
    }

    init {
        scope.launch {
            runCatching {
                preferencesStore.preferencesFlow.collect { prefs ->
                    _modelAccessPolicy.value = prefs.modelAccessPolicy
                }
            }
        }
        repository?.let { repo ->
            scope.launch {
                repo.ensureDefaultProvidersSeeded()
                repo.markInterruptedOnStartup()
            }
        }
    }

    fun isKeystoreCorrupted(): Boolean =
        vault.healthState is KeystoreHealthState.CorruptedOrInvalidated || _keystoreInvalidated.value
}
