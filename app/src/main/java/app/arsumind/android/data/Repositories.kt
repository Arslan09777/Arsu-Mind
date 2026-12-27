package app.arsumind.android.data

import androidx.room.withTransaction
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.core.security.KeystoreVault
import app.arsumind.android.core.security.LogRedactor
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.Constants
import app.arsumind.android.domain.CostEvidence
import app.arsumind.android.domain.CostStatus
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.DiagnosticEvent
import app.arsumind.android.domain.ModelCapabilities
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.domain.RouteCandidate
import app.arsumind.android.providers.AdapterConfig
import app.arsumind.android.providers.AuthTestResult
import app.arsumind.android.providers.ProviderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

class ArsuRepository(
    val db: ArsuDatabase,
    val vault: KeystoreVault,
    val attachmentStore: AttachmentStore,
    val registry: ProviderRegistry
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _diagnostics = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val diagnostics: StateFlow<List<DiagnosticEvent>> = _diagnostics.asStateFlow()

    fun logDiagnostic(tag: String, rawMessage: String) {
        val safe = LogRedactor.redact(rawMessage).take(400)
        _diagnostics.update { list ->
            (listOf(DiagnosticEvent(System.currentTimeMillis(), tag, safe)) + list).take(120)
        }
    }

    suspend fun ensureDefaultProvidersSeeded() = withContext(Dispatchers.IO) {
        val existing = db.providerDao().getAll().map { it.id }.toSet()
        ProviderType.realProviders.forEach { type ->
            if (type.id !in existing && !type.isCustom) {
                db.providerDao().insertIgnore(
                    ProviderEntity(
                        id = type.id,
                        name = type.displayName,
                        baseUrl = type.defaultBaseUrl,
                        adapterType = type.id,
                        enabled = true,
                        allowInAuto = type == ProviderType.OPENROUTER,
                        allowText = false,
                        allowContext = false,
                        allowImages = false
                    )
                )
            }
        }
    }

    suspend fun markInterruptedOnStartup() = withContext(Dispatchers.IO) {
        val count = db.messageDao().markInFlightInterrupted()
        if (count > 0) logDiagnostic("startup", "Marked $count interrupted in-flight message(s).")
        val cutoff = System.currentTimeMillis() - Constants.TRASH_RETENTION_MS
        db.chatDao().purgeExpiredTrash(cutoff)
        attachmentStore.clearTempAttachments()
    }

    val activeChats: Flow<List<ChatEntity>> = db.chatDao().observeActiveChats()
    val archivedChats: Flow<List<ChatEntity>> = db.chatDao().observeArchivedChats()
    val trashChats: Flow<List<ChatEntity>> = db.chatDao().observeTrashChats()
    val providers: Flow<List<ProviderEntity>> = db.providerDao().observeAll()
    val credentials: Flow<List<CredentialEntity>> = db.credentialDao().observeAll()
    val models: Flow<List<ModelEntity>> = db.modelDao().observeAll()
    val costEvidence: Flow<List<CostEvidenceEntity>> = db.costEvidenceDao().observeAll()
    val rateLimits: Flow<List<RateLimitEntity>> = db.rateLimitDao().observeAll()
    val generatedFiles: Flow<List<GeneratedFileEntity>> = db.generatedFileDao().observeActive()
    val trashFiles: Flow<List<GeneratedFileEntity>> = db.generatedFileDao().observeTrash()
    val businessProfiles: Flow<List<BusinessProfileEntity>> = db.businessProfileDao().observeAll()
    val modelHealthTester = app.arsumind.android.domain.ModelHealthTester(this)

    // Keep key preferences in memory only. Never write a credential or secret into model metadata.
    private val catalogs = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    private fun rememberCatalog(vaultRef: String, result: AuthTestResult) {
        if (result.models.isNotEmpty()) catalogs.update { it + (vaultRef to result.models.map { m -> m.modelId }.toSet()) }
    }
    private val testedKeys = MutableStateFlow<Map<Pair<String,String>,String>>(emptyMap())
    fun preferTestedKey(c: RouteCandidate) {
        testedKeys.update { it + ((c.providerId to c.modelId) to c.credentialId) }
    }
    private fun preferVerified(routes: List<RouteCandidate>, keys: Map<Pair<String,String>,String>) =
        if (keys.isEmpty()) routes else routes.sortedByDescending { keys[it.providerId to it.modelId] == it.credentialId }

    fun observeAllRouteCandidates(): Flow<List<RouteCandidate>> = combine(
        providers,
        credentials,
        models,
        costEvidence,
        rateLimits
    ) { provs, creds, mods, evs, rls ->
        { available: Map<String,Set<String>> -> buildRouteCandidates(provs, creds, mods, evs, rls, emptyList(), available) }
    }.combine(catalogs) { build, available -> build(available) }.combine(testedKeys) { routes, keys -> preferVerified(routes, keys) }.flowOn(Dispatchers.Default).conflate()

    suspend fun getRouteCandidatesSnapshot(): List<RouteCandidate> = withContext(Dispatchers.IO) {
        val provs = db.providerDao().getAll()
        val creds = db.credentialDao().getAll()
        val mods = db.modelDao().getAll()
        val evs = db.costEvidenceDao().getAll()
        val rls = db.rateLimitDao().getAll()
        val recent = db.attemptDao().getSince(System.currentTimeMillis() - 7L * 24L * 3600_000L)
        preferVerified(buildRouteCandidates(provs, creds, mods, evs, rls, recent, catalogs.value), testedKeys.value)
    }

    private fun buildRouteCandidates(
        provs: List<ProviderEntity>,
        creds: List<CredentialEntity>,
        mods: List<ModelEntity>,
        evs: List<CostEvidenceEntity>,
        rls: List<RateLimitEntity>,
        attempts: List<AttemptEntity>,
        available: Map<String,Set<String>>
    ): List<RouteCandidate> {
        val provMap = provs.associateBy { it.id }
        val evMap = evs.associateBy { it.id }
        val rlMap = rls.associateBy { it.quotaGroup }
        val attemptStats = attempts.groupBy { "${it.providerId}:${it.modelId}" }

        val grouped = mods.groupBy { it.providerId }
        val out = mutableListOf<RouteCandidate>()
        creds.forEach { cred ->
            val prov = provMap[cred.providerId] ?: return@forEach
            val type = ProviderType.fromId(prov.adapterType)
            val customHeaders = parseHeaders(prov.customHeadersJson)
            val provModels = grouped[prov.id].orEmpty()
            val catalog = available[cred.vaultRef]
            provModels.forEach modelLoop@ { model ->
                if (catalog != null && !type.isCustom && !model.isManual && model.modelId !in catalog) return@modelLoop
                val evEntity = model.costEvidenceId?.let { evMap[it] }
                val evidence = evEntity?.let {
                    CostEvidence(
                        id = it.id,
                        providerId = it.providerId,
                        modelId = it.modelId,
                        accountScope = it.accountScope,
                        route = it.route,
                        source = it.source,
                        checkedAtMillis = it.checkedAtMillis,
                        expiresAtMillis = it.expiresAtMillis,
                        status = runCatching { CostStatus.valueOf(it.status) }.getOrDefault(CostStatus.UNKNOWN),
                        hardStopVerified = it.hardStopVerified,
                        hasPaidExtrasRisk = it.hasPaidExtrasRisk,
                        notes = it.notes
                    )
                }
                val stats = attemptStats["${prov.id}:${model.modelId}"].orEmpty()
                val successRate = if (stats.isNotEmpty()) {
                    stats.count { it.status == "SUCCESS" }.toDouble() / stats.size.toDouble()
                } else null
                val firstTokens = stats.mapNotNull { it.firstTokenMs }
                val avgFt = if (firstTokens.isNotEmpty()) firstTokens.average() else null

                val categories = model.capabilitiesCsv
                    .split(',')
                    .mapNotNull { runCatching { app.arsumind.android.domain.ModelCapabilityCategory.valueOf(it.trim()) }.getOrNull() }
                    .toSet()
                    .ifEmpty { setOf(app.arsumind.android.domain.ModelCapabilityCategory.CHAT) }
                val health = runCatching {
                    app.arsumind.android.domain.ModelHealthStatus.valueOf(model.healthStatus)
                }.getOrDefault(app.arsumind.android.domain.ModelHealthStatus.NOT_TESTED)

                out.add(
                    RouteCandidate(
                        providerId = prov.id,
                        providerType = type,
                        providerName = prov.name,
                        baseUrl = prov.baseUrl,
                        credentialId = cred.id,
                        credentialAlias = cred.alias,
                        vaultRef = cred.vaultRef,
                        quotaGroup = cred.quotaGroup,
                        modelId = model.modelId,
                        modelDisplayName = model.customDisplayName?.takeIf { it.isNotBlank() } ?: model.displayName,
                        capabilities = ModelCapabilities(
                            supportsText = model.supportsText,
                            supportsVision = model.supportsVision,
                            supportsStreaming = model.supportsStreaming,
                            supportsReasoning = app.arsumind.android.domain.ModelCapabilityCategory.REASONING in categories,
                            supportsCoding = app.arsumind.android.domain.ModelCapabilityCategory.CODING in categories,
                            supportsStructuredOutput = model.supportsStructuredOutput,
                            supportsToolCalling = model.supportsToolCalling,
                            isEmbeddingOnly = !model.supportsText || categories.none { it.isChatCompatible },
                            categories = categories
                        ),
                        contextLimit = model.contextLimit,
                        costEvidence = evidence,
                        consent = ConsentScope(
                            allowInAuto = prov.allowInAuto,
                            allowText = prov.allowText,
                            allowContext = prov.allowContext,
                            allowImages = prov.allowImages
                        ),
                        providerEnabled = prov.enabled,
                        credentialEnabled = cred.enabled,
                        isFavorite = model.isFavorite,
                        isRetired = model.isRetired,
                        recentSuccessRate = successRate,
                        avgFirstTokenMs = avgFt ?: model.lastFirstTokenMs?.toDouble(),
                        cooldownUntilMillis = rlMap[cred.quotaGroup]?.cooldownUntilMillis,
                        customHeaders = customHeaders,
                        healthStatus = health,
                        isHidden = model.isHidden,
                        isPinned = model.isPinned,
                        inMyModels = model.inMyModels,
                        modelAllowInAuto = model.allowInAuto,
                        userApprovedLimitedFree = model.userApprovedLimitedFree,
                        lastTestedMillis = model.lastTestedMillis,
                        lastTestError = model.lastTestError
                    )
                )
            }
        }
        return out
    }

    sealed interface SaveKeyResult {
        data class Saved(val provider: ProviderEntity, val credential: CredentialEntity) : SaveKeyResult
        data object DuplicateKey : SaveKeyResult
        data object HostChangedRequiresNewKey : SaveKeyResult
        data class Error(val message: String) : SaveKeyResult
    }

    /**
     * Tests an entered API key strictly IN MEMORY.
     * NEVER creates, modifies, overwrites, or deletes any saved credential, provider, or Keystore entry!
     */
    suspend fun testCandidateConnectionInMemory(
        type: ProviderType,
        baseUrl: String,
        rawApiKey: String,
        customHeaders: Map<String, String> = emptyMap(),
        existingProviderId: String? = null
    ): AuthTestResult = withContext(Dispatchers.IO) {
        val trimmedKey = rawApiKey.trim()
        val effectiveUrl = baseUrl.ifBlank { type.defaultBaseUrl }.trimEnd('/')
        val provId = existingProviderId ?: type.id
        val adapter = registry.adapterFor(type)
        val config = AdapterConfig(
            providerId = provId,
            providerType = type,
            baseUrl = effectiveUrl,
            customHeaders = customHeaders,
            quotaGroup = "${provId}_test"
        )
        try {
            adapter.testAuth(config, trimmedKey)
        } catch (e: Exception) {
            AuthTestResult(
                status = CredentialStatus.NETWORK_ERROR,
                error = app.arsumind.android.core.network.ErrorNormalizer.fromException(e),
                note = LogRedactor.redact(e.message ?: "Connection test failed.")
            )
        }
    }

    suspend fun saveProviderAndKeyResult(
        type: ProviderType,
        displayName: String,
        baseUrl: String,
        apiKey: String,
        alias: String,
        consent: ConsentScope,
        existingProviderId: String? = null,
        existingCredentialId: String? = null,
        testedResult: AuthTestResult? = null
    ): SaveKeyResult = withContext(Dispatchers.IO) {
        var newVaultRefWritten: String? = null
        var oldVaultRefToDelete: String? = null
        try {
            val trimmedKey = apiKey.trim()
            val cleanUrl = baseUrl.ifBlank { type.defaultBaseUrl }.trimEnd('/')
            val host = HostValidator.extractHostOrFallback(cleanUrl)

            val existingCred = existingCredentialId?.let { db.credentialDao().getById(it) }
            // Never allow editing an existing credential to silently point to a different ProviderType!
            val targetProviderId = when {
                existingCred != null -> existingCred.providerId
                existingProviderId != null && !type.isCustom -> type.id
                existingProviderId != null -> existingProviderId
                type.isCustom -> "custom_${UUID.randomUUID().toString().take(8)}"
                else -> type.id
            }

            // Guard custom host change: require entering the new host's API key BEFORE detaching old secret!
            val hostChanged = existingCred != null &&
                existingCred.boundHost.isNotBlank() &&
                !existingCred.boundHost.equals(host, ignoreCase = true)
            if (hostChanged && trimmedKey.isEmpty()) {
                return@withContext SaveKeyResult.HostChangedRequiresNewKey
            }

            if (existingCred == null && trimmedKey.isEmpty()) {
                return@withContext SaveKeyResult.Error("API key required.")
            }

            // Duplicate detection using non-reversible SHA-256 fingerprint (never stores plaintext!).
            val fingerprint = if (trimmedKey.isNotEmpty()) {
                KeystoreVault.computeKeyFingerprint(targetProviderId, host, trimmedKey)
            } else {
                existingCred?.keyFingerprint.orEmpty()
            }
            if (fingerprint.isNotEmpty()) {
                val dup = db.credentialDao().getForProvider(targetProviderId).firstOrNull {
                    it.id != existingCred?.id && it.keyFingerprint == fingerprint
                }
                if (dup != null) {
                    return@withContext SaveKeyResult.DuplicateKey
                }
            }

            val prevProvider = db.providerDao().getById(targetProviderId)
            val provider = ProviderEntity(
                id = targetProviderId,
                name = displayName.ifBlank { type.displayName },
                baseUrl = cleanUrl,
                adapterType = type.id,
                enabled = prevProvider?.enabled ?: true,
                allowInAuto = consent.allowInAuto,
                allowText = consent.allowText,
                allowContext = consent.allowContext,
                allowImages = consent.allowImages,
                customHeadersJson = prevProvider?.customHeadersJson ?: "{}",
                lastModelsSyncMillis = prevProvider?.lastModelsSyncMillis
            )

            val credId = existingCred?.id ?: "cred_${UUID.randomUUID().toString().take(8)}"
            val oldVaultRef = existingCred?.vaultRef
            // Write replacements to a fresh vaultRef and only delete the previous vaultRef AFTER DB commit & readback.
            val vaultRef = if (trimmedKey.isNotEmpty()) {
                "vref_${credId}_${UUID.randomUUID().toString().take(6)}"
            } else {
                oldVaultRef ?: "vref_$credId"
            }

            val finalMasked = if (trimmedKey.isNotEmpty()) {
                vault.storeSecret(vaultRef, trimmedKey)
                newVaultRefWritten = vaultRef
                if (oldVaultRef != null && oldVaultRef != vaultRef) {
                    oldVaultRefToDelete = oldVaultRef
                }
                LogRedactor.maskKey(trimmedKey)
            } else {
                existingCred?.maskedLastFour.orEmpty()
            }

            val resolvedStatus = when {
                testedResult != null && trimmedKey.isNotEmpty() -> testedResult.status.name
                trimmedKey.isNotEmpty() -> CredentialStatus.UNVERIFIED.name
                else -> existingCred?.status ?: CredentialStatus.UNVERIFIED.name
            }
            val resolvedNote = when {
                testedResult != null && trimmedKey.isNotEmpty() ->
                    LogRedactor.redact(testedResult.note.ifBlank { testedResult.error?.safeMessage.orEmpty() })
                trimmedKey.isNotEmpty() -> ""
                else -> existingCred?.lastTestNote.orEmpty()
            }
            val now = System.currentTimeMillis()
            val cred = CredentialEntity(
                id = credId,
                providerId = targetProviderId,
                alias = alias.trim().ifBlank { "${provider.name} key" },
                maskedLastFour = finalMasked,
                vaultRef = vaultRef,
                quotaGroup = existingCred?.quotaGroup ?: "${targetProviderId}_default",
                enabled = existingCred?.enabled ?: true,
                status = resolvedStatus,
                lastTestedMillis = if (testedResult != null && trimmedKey.isNotEmpty()) now else existingCred?.lastTestedMillis,
                lastTestNote = resolvedNote,
                boundHost = host,
                keyFingerprint = fingerprint
            )

            val endpointChanged = prevProvider != null &&
                !prevProvider.baseUrl.equals(cleanUrl, ignoreCase = true)
            val keyReplaced = existingCred != null && trimmedKey.isNotEmpty()
            db.withTransaction {
                // Uses Room @Upsert (ON CONFLICT DO UPDATE), never DELETE+INSERT.
                db.providerDao().upsert(provider)
                db.credentialDao().upsert(cred)
                if (endpointChanged || keyReplaced) {
                    db.modelDao().resetHealthForProvider(targetProviderId)
                }
                if (testedResult != null && testedResult.models.isNotEmpty()) {
                    persistDiscoveredModels(provider, testedResult.models, now)
                }
            }

            if (testedResult != null) rememberCatalog(vaultRef, testedResult)
            // Defensive readback verification: never report Saved unless the row is actually present in SQLCipher.
            val persisted = db.credentialDao().getById(credId)
            if (persisted == null || persisted.vaultRef != vaultRef) {
                newVaultRefWritten?.let { vault.deleteSecret(it) }
                logDiagnostic("keys", "Credential readback check failed after save for $targetProviderId.")
                return@withContext SaveKeyResult.Error("API key could not be verified in local database.")
            }

            // Safe to remove superseded secret now that the new credential is verified on disk.
            oldVaultRefToDelete?.let { vault.deleteSecret(it) }

            SaveKeyResult.Saved(provider, persisted)
        } catch (e: Exception) {
            newVaultRefWritten?.let { runCatching { vault.deleteSecret(it) } }
            val safe = LogRedactor.redact(e.message ?: e.javaClass.simpleName)
            logDiagnostic("keys", "Save API key failed: $safe")
            SaveKeyResult.Error("Could not save encrypted key: $safe")
        }
    }

    suspend fun saveProviderAndKey(
        type: ProviderType,
        displayName: String,
        baseUrl: String,
        apiKey: String,
        alias: String,
        consent: ConsentScope,
        existingProviderId: String? = null,
        existingCredentialId: String? = null
    ): Pair<ProviderEntity, CredentialEntity> {
        return when (val res = saveProviderAndKeyResult(
            type, displayName, baseUrl, apiKey, alias, consent, existingProviderId, existingCredentialId
        )) {
            is SaveKeyResult.Saved -> res.provider to res.credential
            is SaveKeyResult.DuplicateKey -> error("Duplicate API key")
            is SaveKeyResult.HostChangedRequiresNewKey -> error("Re-enter API key for new host")
            is SaveKeyResult.Error -> error(res.message)
        }
    }

    suspend fun updateProviderConsent(providerId: String, consent: ConsentScope) = withContext(Dispatchers.IO) {
        db.providerDao().updateConsent(
            id = providerId,
            allowInAuto = consent.allowInAuto,
            allowText = consent.allowText,
            allowContext = consent.allowContext,
            allowImages = consent.allowImages
        )
    }

    suspend fun testAndSyncModels(credentialId: String): AuthTestResult = withContext(Dispatchers.IO) {
        val cred = db.credentialDao().getById(credentialId)
            ?: return@withContext AuthTestResult(CredentialStatus.UNVERIFIED, note = "Credential not found.")
        val prov = db.providerDao().getById(cred.providerId)
            ?: return@withContext AuthTestResult(CredentialStatus.UNVERIFIED, note = "Provider not found.")

        val apiKey = when (val read = vault.readSecretResult(cred.vaultRef)) {
            is app.arsumind.android.core.security.VaultReadResult.Found -> read.plaintext
            is app.arsumind.android.core.security.VaultReadResult.Missing -> {
                return@withContext AuthTestResult(
                    CredentialStatus.DETACHED_HOST_CHANGED,
                    note = "No key stored in vault for this entry. Edit and re-enter API key."
                )
            }
            is app.arsumind.android.core.security.VaultReadResult.DecryptionFailed -> {
                logDiagnostic("vault", read.reason)
                return@withContext AuthTestResult(
                    CredentialStatus.UNVERIFIED,
                    note = "Saved key could not be decrypted by Android Keystore. Do not overwrite blindly."
                )
            }
        }

        val type = ProviderType.fromId(prov.adapterType)
        val adapter = registry.adapterFor(type)
        val config = AdapterConfig(
            providerId = prov.id,
            providerType = type,
            baseUrl = prov.baseUrl,
            customHeaders = parseHeaders(prov.customHeadersJson),
            quotaGroup = cred.quotaGroup
        )
        val res = try {
            adapter.testAuth(config, apiKey)
        } catch (e: Exception) {
            AuthTestResult(
                status = CredentialStatus.NETWORK_ERROR,
                error = app.arsumind.android.core.network.ErrorNormalizer.fromException(e),
                note = LogRedactor.redact(e.message ?: "Connection failed.")
            )
        }
        val now = System.currentTimeMillis()
        // Targeted UPDATE never clears maskedLastFour, vaultRef, boundHost, or keyFingerprint on test failure!
        db.credentialDao().updateTestStatus(
            id = cred.id,
            status = res.status.name,
            lastTestedMillis = now,
            lastTestNote = LogRedactor.redact(res.note.ifBlank { res.error?.safeMessage.orEmpty() })
        )

        if (res.models.isNotEmpty()) {
            db.withTransaction {
                persistDiscoveredModels(prov, res.models, now)
            }
            rememberCatalog(cred.vaultRef, res)
            logDiagnostic("models", "Synced ${res.models.size} models for ${prov.name} (${res.status.name}).")
        } else if (res.error != null) {
            logDiagnostic("auth", "${prov.name} check failed: ${res.error.kind} (${res.error.httpCode ?: "-"})")
        }
        res
    }

    private suspend fun persistDiscoveredModels(
        prov: ProviderEntity,
        models: List<app.arsumind.android.providers.DiscoveredModel>,
        now: Long
    ) {
        val evEntities = models.map { m ->
            val e = m.costEvidence
            CostEvidenceEntity(
                id = e.id,
                providerId = e.providerId,
                modelId = e.modelId,
                accountScope = e.accountScope,
                route = e.route,
                source = e.source,
                checkedAtMillis = e.checkedAtMillis,
                expiresAtMillis = e.expiresAtMillis,
                status = e.status.name,
                hardStopVerified = e.hardStopVerified,
                hasPaidExtrasRisk = e.hasPaidExtrasRisk,
                notes = e.notes
            )
        }
        db.costEvidenceDao().upsertAll(evEntities)

        val prevModels = db.modelDao().getForProvider(prov.id).associateBy { it.modelId }
        val modelEntities = models.map { m ->
            val prev = prevModels[m.modelId]
            val capsCsv = m.capabilities.categories.joinToString(",") { it.name }.ifBlank { "CHAT" }
            ModelEntity(
                providerId = prov.id,
                modelId = m.modelId,
                displayName = m.displayName,
                supportsText = m.capabilities.supportsText,
                supportsVision = m.capabilities.supportsVision || (prev?.supportsVision ?: false),
                supportsStreaming = m.capabilities.supportsStreaming,
                contextLimit = m.contextLimit,
                costEvidenceId = m.costEvidence.id,
                isFavorite = prev?.isFavorite ?: false,
                isRetired = false,
                isManual = prev?.isManual ?: false,
                updatedAtMillis = now,
                healthStatus = if (prev?.healthStatus == "DEPRECATED") "NOT_TESTED" else prev?.healthStatus ?: "NOT_TESTED",
                lastTestedMillis = prev?.lastTestedMillis,
                lastTestError = prev?.lastTestError.orEmpty(),
                lastLatencyMs = prev?.lastLatencyMs,
                lastFirstTokenMs = prev?.lastFirstTokenMs,
                successCount = prev?.successCount ?: 0,
                failureCount = prev?.failureCount ?: 0,
                isHidden = prev?.isHidden ?: false,
                isPinned = prev?.isPinned ?: false,
                // Never populate My Models directly from raw provider catalogue: require passing inference test.
                inMyModels = prev?.inMyModels ?: (prev?.healthStatus == "WORKING"),
                allowInAuto = prev?.allowInAuto ?: m.capabilities.isChatCompatible,
                customDisplayName = prev?.customDisplayName,
                capabilitiesCsv = capsCsv,
                userApprovedLimitedFree = prev?.userApprovedLimitedFree ?: false,
                supportsStructuredOutput = m.capabilities.supportsStructuredOutput || prev?.supportsStructuredOutput == true,
                supportsToolCalling = m.capabilities.supportsToolCalling
            )
        }
        db.modelDao().upsertAll(modelEntities)
        val activeIds = models.map { it.modelId }
        // A single account's catalogue cannot retire models offered by a sibling key.
        if (activeIds.isNotEmpty() && db.credentialDao().getForProvider(prov.id).size == 1) {
            db.modelDao().markRetiredNotIn(prov.id, activeIds)
        }
        // Targeted UPDATE prevents ON DELETE CASCADE on credentials & models!
        db.providerDao().updateLastSync(prov.id, now)
    }

    suspend fun markModelWorkingFromChat(
        providerId: String,
        modelId: String,
        latencyMs: Long?,
        firstTokenMs: Long?
    ) = withContext(Dispatchers.IO) {
        db.modelDao().markWorkingFromChat(
            providerId = providerId,
            modelId = modelId,
            testedAt = System.currentTimeMillis(),
            latencyMs = latencyMs,
            firstTokenMs = firstTokenMs
        )
    }

    suspend fun cleanNonWorkingModels(providerId: String? = null) = withContext(Dispatchers.IO) {
        if (providerId != null) db.modelDao().cleanNonWorkingModels(providerId)
        else db.modelDao().cleanAllNonWorkingModels()
    }

    suspend fun addManualModel(
        providerId: String,
        modelId: String,
        supportsVision: Boolean,
        contextLimit: Int
    ) = withContext(Dispatchers.IO) {
        val prov = db.providerDao().getById(providerId) ?: return@withContext
        val cleanId = modelId.trim()
        if (cleanId.isEmpty()) return@withContext
        val type = ProviderType.fromId(prov.adapterType)
        val adapter = registry.adapterFor(type)
        val config = AdapterConfig(prov.id, type, prov.baseUrl)
        val ev = adapter.classifyCost(config, cleanId, prov.id, null, System.currentTimeMillis())
        db.costEvidenceDao().upsert(
            CostEvidenceEntity(
                id = ev.id,
                providerId = ev.providerId,
                modelId = ev.modelId,
                accountScope = ev.accountScope,
                route = ev.route,
                source = ev.source,
                checkedAtMillis = ev.checkedAtMillis,
                expiresAtMillis = ev.expiresAtMillis,
                status = ev.status.name,
                hardStopVerified = ev.hardStopVerified,
                hasPaidExtrasRisk = ev.hasPaidExtrasRisk,
                notes = ev.notes
            )
        )
        db.modelDao().upsert(
            ModelEntity(
                providerId = prov.id,
                modelId = cleanId,
                displayName = cleanId,
                supportsText = true,
                supportsVision = supportsVision,
                supportsStreaming = true,
                contextLimit = contextLimit.coerceAtLeast(4096),
                costEvidenceId = ev.id,
                isFavorite = false,
                isRetired = false,
                isManual = true,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun markCostEvidenceConfirmedFree(
        providerId: String,
        modelId: String,
        hardStopConfirmed: Boolean
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val evId = "ev_user_${providerId}_${modelId.hashCode()}"
        val ev = CostEvidenceEntity(
            id = evId,
            providerId = providerId,
            modelId = modelId,
            accountScope = providerId,
            route = db.providerDao().getById(providerId)?.baseUrl.orEmpty(),
            source = "owner_verified_free_tier",
            checkedAtMillis = now,
            expiresAtMillis = now + Constants.MAX_EVIDENCE_AGE_MS,
            status = if (hardStopConfirmed) CostStatus.VERIFIED_FREE.name else CostStatus.LIMITED_FREE.name,
            hardStopVerified = hardStopConfirmed,
            hasPaidExtrasRisk = false,
            notes = "Verified by owner on account tier."
        )
        db.costEvidenceDao().upsert(ev)
        val model = db.modelDao().getForProvider(providerId).firstOrNull { it.modelId == modelId }
        if (model != null) {
            db.modelDao().upsert(model.copy(costEvidenceId = evId, updatedAtMillis = now))
        }
    }

    suspend fun deleteCredentialKeepChats(credentialId: String) = withContext(Dispatchers.IO) {
        val cred = db.credentialDao().getById(credentialId) ?: return@withContext
        vault.deleteSecret(cred.vaultRef)
        db.credentialDao().deleteById(credentialId)
        logDiagnostic("keys", "Deleted API key ${cred.alias}; saved chats preserved.")
    }

    suspend fun cleanupOrphanFiles(): Int = withContext(Dispatchers.IO) {
        attachmentStore.clearTempAttachments()
        val valid = db.attachmentDao().getAllPrivateRefs().toSet()
        attachmentStore.cleanupOrphans(valid)
    }

    fun generateLocalTitle(firstUserPrompt: String): String {
        val clean = firstUserPrompt.replace(Regex("\\s+"), " ").trim()
        return if (clean.length <= 42) clean else clean.take(40).trimEnd() + "…"
    }

    private fun parseHeaders(raw: String): Map<String, String> = runCatching {
        val obj = json.parseToJsonElement(raw).jsonObject
        obj.mapValues { it.value.jsonPrimitive.content }
    }.getOrDefault(emptyMap())
}
