package app.arsumind.android.data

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
                db.providerDao().upsert(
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

    fun observeAllRouteCandidates(): Flow<List<RouteCandidate>> = combine(
        providers,
        credentials,
        models,
        costEvidence,
        rateLimits
    ) { provs, creds, mods, evs, rls ->
        buildRouteCandidates(provs, creds, mods, evs, rls, emptyList())
    }

    suspend fun getRouteCandidatesSnapshot(): List<RouteCandidate> = withContext(Dispatchers.IO) {
        val provs = db.providerDao().getAll()
        val creds = db.credentialDao().getAll()
        val mods = db.modelDao().getAll()
        val evs = db.costEvidenceDao().getAll()
        val rls = db.rateLimitDao().getAll()
        val recent = db.attemptDao().getSince(System.currentTimeMillis() - 7L * 24L * 3600_000L)
        buildRouteCandidates(provs, creds, mods, evs, rls, recent)
    }

    private fun buildRouteCandidates(
        provs: List<ProviderEntity>,
        creds: List<CredentialEntity>,
        mods: List<ModelEntity>,
        evs: List<CostEvidenceEntity>,
        rls: List<RateLimitEntity>,
        attempts: List<AttemptEntity>
    ): List<RouteCandidate> {
        val provMap = provs.associateBy { it.id }
        val evMap = evs.associateBy { it.id }
        val rlMap = rls.associateBy { it.quotaGroup }
        val attemptStats = attempts.groupBy { "${it.providerId}:${it.modelId}" }

        val out = mutableListOf<RouteCandidate>()
        creds.forEach { cred ->
            val prov = provMap[cred.providerId] ?: return@forEach
            val type = ProviderType.fromId(prov.adapterType)
            val customHeaders = parseHeaders(prov.customHeadersJson)
            val provModels = mods.filter { it.providerId == prov.id }
            provModels.forEach { model ->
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
                        modelDisplayName = model.displayName,
                        capabilities = ModelCapabilities(
                            supportsText = model.supportsText,
                            supportsVision = model.supportsVision,
                            supportsStreaming = model.supportsStreaming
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
                        avgFirstTokenMs = avgFt,
                        cooldownUntilMillis = rlMap[cred.quotaGroup]?.cooldownUntilMillis,
                        customHeaders = customHeaders
                    )
                )
            }
        }
        return out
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
    ): Pair<ProviderEntity, CredentialEntity> = withContext(Dispatchers.IO) {
        val providerId = existingProviderId ?: if (type.isCustom) "custom_${UUID.randomUUID().toString().take(8)}" else type.id
        val cleanUrl = baseUrl.ifBlank { type.defaultBaseUrl }.trimEnd('/')
        val host = HostValidator.extractHostOrFallback(cleanUrl)

        val prevProvider = db.providerDao().getById(providerId)
        val provider = ProviderEntity(
            id = providerId,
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
        db.providerDao().upsert(provider)

        val credId = existingCredentialId ?: "cred_${UUID.randomUUID().toString().take(8)}"
        val existingCred = db.credentialDao().getById(credId)

        // Detach old secret if custom host changed!
        val hostChanged = existingCred != null && existingCred.boundHost.isNotBlank() && existingCred.boundHost != host
        val vaultRef = existingCred?.vaultRef ?: "vref_$credId"
        if (hostChanged) {
            vault.deleteSecret(vaultRef)
            logDiagnostic("security", "Custom host changed for ${provider.name}; old secret detached.")
        }

        val finalMasked = if (apiKey.isNotBlank()) {
            vault.storeSecret(vaultRef, apiKey.trim())
            LogRedactor.maskKey(apiKey)
        } else {
            existingCred?.maskedLastFour.orEmpty()
        }

        val cred = CredentialEntity(
            id = credId,
            providerId = providerId,
            alias = alias.ifBlank { "${provider.name} key" },
            maskedLastFour = if (hostChanged && apiKey.isBlank()) "" else finalMasked,
            vaultRef = vaultRef,
            quotaGroup = existingCred?.quotaGroup ?: "${providerId}_default",
            enabled = existingCred?.enabled ?: true,
            status = when {
                hostChanged && apiKey.isBlank() -> CredentialStatus.DETACHED_HOST_CHANGED.name
                apiKey.isNotBlank() -> CredentialStatus.UNVERIFIED.name
                else -> existingCred?.status ?: CredentialStatus.UNVERIFIED.name
            },
            lastTestedMillis = if (hostChanged && apiKey.isBlank()) null else existingCred?.lastTestedMillis,
            lastTestNote = if (hostChanged && apiKey.isBlank()) "Host changed — re-enter key" else existingCred?.lastTestNote.orEmpty(),
            boundHost = host
        )
        db.credentialDao().upsert(cred)
        provider to cred
    }

    suspend fun updateProviderConsent(providerId: String, consent: ConsentScope) = withContext(Dispatchers.IO) {
        val prov = db.providerDao().getById(providerId) ?: return@withContext
        db.providerDao().upsert(
            prov.copy(
                allowInAuto = consent.allowInAuto,
                allowText = consent.allowText,
                allowContext = consent.allowContext,
                allowImages = consent.allowImages
            )
        )
    }

    suspend fun testAndSyncModels(credentialId: String): AuthTestResult = withContext(Dispatchers.IO) {
        val cred = db.credentialDao().getById(credentialId)
            ?: return@withContext AuthTestResult(CredentialStatus.UNVERIFIED, note = "Credential not found.")
        val prov = db.providerDao().getById(cred.providerId)
            ?: return@withContext AuthTestResult(CredentialStatus.UNVERIFIED, note = "Provider not found.")
        val apiKey = vault.readSecret(cred.vaultRef)
            ?: return@withContext AuthTestResult(CredentialStatus.DETACHED_HOST_CHANGED, note = "No key stored. Re-enter API key.")

        val type = ProviderType.fromId(prov.adapterType)
        val adapter = registry.adapterFor(type)
        val config = AdapterConfig(
            providerId = prov.id,
            providerType = type,
            baseUrl = prov.baseUrl,
            customHeaders = parseHeaders(prov.customHeadersJson),
            quotaGroup = cred.quotaGroup
        )
        val res = adapter.testAuth(config, apiKey)
        val now = System.currentTimeMillis()
        db.credentialDao().upsert(
            cred.copy(
                status = res.status.name,
                lastTestedMillis = now,
                lastTestNote = LogRedactor.redact(res.note.ifBlank { res.error?.safeMessage.orEmpty() })
            )
        )

        if (res.models.isNotEmpty()) {
            val evEntities = res.models.map { m ->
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
            val modelEntities = res.models.map { m ->
                val prev = prevModels[m.modelId]
                ModelEntity(
                    providerId = prov.id,
                    modelId = m.modelId,
                    displayName = m.displayName,
                    supportsText = m.capabilities.supportsText,
                    supportsVision = m.capabilities.supportsVision,
                    supportsStreaming = m.capabilities.supportsStreaming,
                    contextLimit = m.contextLimit,
                    costEvidenceId = m.costEvidence.id,
                    isFavorite = prev?.isFavorite ?: false,
                    isRetired = false,
                    isManual = prev?.isManual ?: false,
                    updatedAtMillis = now
                )
            }
            db.modelDao().upsertAll(modelEntities)
            val activeIds = res.models.map { it.modelId }
            db.modelDao().markRetiredNotIn(prov.id, activeIds)
            db.providerDao().upsert(prov.copy(lastModelsSyncMillis = now))
            logDiagnostic("models", "Synced ${res.models.size} models for ${prov.name} (${res.status.name}).")
        } else if (res.error != null) {
            logDiagnostic("auth", "${prov.name} check failed: ${res.error.kind} (${res.error.httpCode ?: "-"})")
        }
        res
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
