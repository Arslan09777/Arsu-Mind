package app.arsumind.android.domain

/**
 * Single authoritative cost, consent, and capability gate invoked BEFORE attaching
 * an API key to ANY outbound request (chat, retry, test generation, alternate reply, continue).
 */
sealed interface GateDecision {
    data class Allow(val candidate: RouteCandidate, val status: CostStatus) : GateDecision
    data class Deny(
        val reason: DenyReason,
        val detail: String,
        val status: CostStatus = CostStatus.UNKNOWN
    ) : GateDecision
}

enum class DenyReason {
    PROVIDER_DISABLED,
    CREDENTIAL_DISABLED,
    NOT_ALLOWED_IN_AUTO,
    MISSING_TEXT_CONSENT,
    MISSING_CONTEXT_CONSENT,
    MISSING_IMAGE_CONSENT,
    MODEL_RETIRED,
    VISION_UNSUPPORTED,
    COOLDOWN_ACTIVE,
    STALE_OR_MISSING_EVIDENCE,
    PAID_EXTRAS_RISK,
    LIMITED_FREE_WITHOUT_HARD_STOP,
    PAID_BLOCKED_STRICT_FREE,
    PAID_REQUIRES_MANUAL_CONFIRM,
    UNKNOWN_COST_BLOCKED,
    FALLBACK_ARRAY_FORBIDDEN,
    POLICY_BLOCKED_USER
}

data class GateRequestContext(
    val strictFreeEnabled: Boolean,
    val isAutoMode: Boolean,
    val includesContextHistory: Boolean,
    val hasAttachments: Boolean,
    val hasPaidFallbackPayload: Boolean = false,
    val paidConfirmedByUserOnce: Boolean = false,
    val policy: ModelAccessPolicy = ModelAccessPolicy(),
    val nowMillis: Long = System.currentTimeMillis()
)

object CostPolicyGate {
    fun evaluate(candidate: RouteCandidate, ctx: GateRequestContext): GateDecision {
        // 0. Never allow paid fallback arrays (e.g. OpenRouter fallback lists with paid entries).
        if (ctx.hasPaidFallbackPayload) {
            return GateDecision.Deny(
                reason = DenyReason.FALLBACK_ARRAY_FORBIDDEN,
                detail = "Paid fallback routes are forbidden."
            )
        }

        // 1. Enabled, policy, hidden, capability & model health checks.
        if (!candidate.providerEnabled) {
            return GateDecision.Deny(DenyReason.PROVIDER_DISABLED, "Provider is disabled.")
        }
        if (!candidate.credentialEnabled) {
            return GateDecision.Deny(DenyReason.CREDENTIAL_DISABLED, "API key is disabled.")
        }
        if (candidate.isRetired) {
            return GateDecision.Deny(DenyReason.MODEL_RETIRED, "Model is retired.")
        }
        if (candidate.isHidden && ctx.isAutoMode) {
            return GateDecision.Deny(DenyReason.NOT_ALLOWED_IN_AUTO, "Model is hidden by user.")
        }
        if (!candidate.providerType.isFake && !candidate.capabilities.isChatCompatible) {
            return GateDecision.Deny(
                DenyReason.VISION_UNSUPPORTED,
                "${candidate.modelDisplayName} is a specialized non-chat model."
            )
        }
        if (candidate.providerType == ProviderType.NVIDIA_NIM && !ctx.policy.includeNvidiaNimModels) {
            return GateDecision.Deny(
                DenyReason.NOT_ALLOWED_IN_AUTO,
                "NVIDIA NIM models are disabled in Model Access Policy."
            )
        }
        if (candidate.providerType.isFreeDeveloperTier &&
            candidate.providerType != ProviderType.OPENROUTER &&
            candidate.providerType != ProviderType.NVIDIA_NIM &&
            !ctx.policy.includeFreeDeveloperApis &&
            ctx.isAutoMode
        ) {
            return GateDecision.Deny(
                DenyReason.NOT_ALLOWED_IN_AUTO,
                "Free developer APIs are disabled in Model Access Policy."
            )
        }
        if (ctx.isAutoMode && !candidate.consent.allowInAuto && !candidate.providerType.isFake) {
            return GateDecision.Deny(DenyReason.NOT_ALLOWED_IN_AUTO, "Provider is not allowed in Smart Auto.")
        }
        if (ctx.isAutoMode && !candidate.modelAllowInAuto && !candidate.providerType.isFake) {
            return GateDecision.Deny(DenyReason.NOT_ALLOWED_IN_AUTO, "Model is disabled for Smart Auto.")
        }
        if (ctx.isAutoMode && ctx.policy.selectedModelsOnlyRouting && !candidate.inMyModels && !candidate.providerType.isFake) {
            return GateDecision.Deny(DenyReason.NOT_ALLOWED_IN_AUTO, "Model is not in My Models.")
        }
        if (ctx.isAutoMode && candidate.healthStatus != ModelHealthStatus.WORKING && !candidate.providerType.isFake) {
            return GateDecision.Deny(DenyReason.NOT_ALLOWED_IN_AUTO, "Model has not passed working health test yet.")
        }

        // 2. Explicit per-scope consent checks.
        if (!candidate.providerType.isFake) {
            if (!candidate.consent.allowText) {
                return GateDecision.Deny(DenyReason.MISSING_TEXT_CONSENT, "Text sending consent not granted.")
            }
            if (ctx.includesContextHistory && !candidate.consent.allowContext) {
                return GateDecision.Deny(DenyReason.MISSING_CONTEXT_CONSENT, "Chat context consent not granted.")
            }
            if (ctx.hasAttachments && !candidate.consent.allowImages) {
                return GateDecision.Deny(DenyReason.MISSING_IMAGE_CONSENT, "Image sending consent not granted for ${candidate.providerName}.")
            }
        }

        // 3. Modality compatibility check.
        if (ctx.hasAttachments && !candidate.capabilities.supportsVision) {
            return GateDecision.Deny(DenyReason.VISION_UNSUPPORTED, "${candidate.modelDisplayName} does not support images.")
        }

        // 4. Cooldown check (respects 429 Retry-After per quota group).
        val cooldown = candidate.cooldownUntilMillis
        if (cooldown != null && ctx.nowMillis < cooldown) {
            val remainingSec = ((cooldown - ctx.nowMillis) / 1000L).coerceAtLeast(1L)
            return GateDecision.Deny(DenyReason.COOLDOWN_ACTIVE, "Rate limit cooldown: ${remainingSec}s remaining.")
        }

        // 5. Local / fake demo shortcut (never sends network traffic).
        if (candidate.providerType.isFake) {
            return GateDecision.Allow(candidate, CostStatus.LOCAL)
        }

        // 5b. Custom APIs are user-managed: never block purely because pricing metadata is missing.
        if (candidate.providerType.isCustom) {
            val evStatus = candidate.costEvidence?.status ?: CostStatus.UNKNOWN
            return if (evStatus == CostStatus.PAID && !ctx.policy.allowPaidModels && ctx.strictFreeEnabled) {
                GateDecision.Deny(DenyReason.PAID_BLOCKED_STRICT_FREE, "Paid model blocked by Strict Free policy.", CostStatus.PAID)
            } else {
                GateDecision.Allow(candidate, if (evStatus == CostStatus.UNKNOWN) CostStatus.LOCAL else evStatus)
            }
        }

        // 6. Cost evidence verification & freshness (max 24h or provider expiry).
        val evidence = candidate.costEvidence
            ?: return GateDecision.Deny(
                reason = DenyReason.STALE_OR_MISSING_EVIDENCE,
                detail = "Missing pricing evidence for ${candidate.modelId}.",
                status = CostStatus.UNKNOWN
            )

        val ageMs = ctx.nowMillis - evidence.checkedAtMillis
        if (evidence.isExpired(ctx.nowMillis) || ageMs > Constants.MAX_EVIDENCE_AGE_MS || ageMs < -60_000L) {
            return GateDecision.Deny(
                reason = DenyReason.STALE_OR_MISSING_EVIDENCE,
                detail = "Pricing evidence expired or stale. Refresh required.",
                status = CostStatus.UNKNOWN
            )
        }

        // 7. Extra paid feature risk (paid search/image/cache/reasoning) blocks free path.
        if (evidence.hasPaidExtrasRisk && (ctx.strictFreeEnabled || ctx.isAutoMode) && !ctx.policy.allowPaidModels) {
            return GateDecision.Deny(
                reason = DenyReason.PAID_EXTRAS_RISK,
                detail = "Model may incur paid extra feature charges.",
                status = evidence.status
            )
        }

        // 8. Final status decision matrix honoring ModelAccessPolicy without silently removing protections.
        return when (evidence.status) {
            CostStatus.LOCAL -> GateDecision.Allow(candidate, CostStatus.LOCAL)
            CostStatus.VERIFIED_FREE -> {
                if (ctx.policy.enableFreeModels) {
                    GateDecision.Allow(candidate, CostStatus.VERIFIED_FREE)
                } else {
                    GateDecision.Deny(DenyReason.POLICY_BLOCKED_USER, "Free models are disabled in settings.", CostStatus.VERIFIED_FREE)
                }
            }
            CostStatus.LIMITED_FREE -> {
                when {
                    evidence.hardStopVerified && ctx.policy.enableLimitedFreeModels ->
                        GateDecision.Allow(candidate, CostStatus.LIMITED_FREE)
                    candidate.userApprovedLimitedFree && ctx.policy.enableLimitedFreeModels ->
                        GateDecision.Allow(candidate, CostStatus.LIMITED_FREE)
                    ctx.policy.enableLimitedFreeModels && !ctx.strictFreeEnabled ->
                        GateDecision.Allow(candidate, CostStatus.LIMITED_FREE)
                    else -> GateDecision.Deny(
                        reason = DenyReason.LIMITED_FREE_WITHOUT_HARD_STOP,
                        detail = "This model has a limited free quota. Review access.",
                        status = CostStatus.LIMITED_FREE
                    )
                }
            }
            CostStatus.PAID -> {
                when {
                    ctx.isAutoMode && !ctx.policy.allowPaidFallback -> GateDecision.Deny(
                        reason = DenyReason.PAID_BLOCKED_STRICT_FREE,
                        detail = "Paid model blocked in Smart Auto.",
                        status = CostStatus.PAID
                    )
                    ctx.strictFreeEnabled && !ctx.policy.allowPaidModels -> GateDecision.Deny(
                        reason = DenyReason.PAID_BLOCKED_STRICT_FREE,
                        detail = "Paid model blocked by Strict Free policy.",
                        status = CostStatus.PAID
                    )
                    !ctx.paidConfirmedByUserOnce && !ctx.policy.allowPaidModels -> GateDecision.Deny(
                        reason = DenyReason.PAID_REQUIRES_MANUAL_CONFIRM,
                        detail = "Explicit per-request confirmation required for paid call.",
                        status = CostStatus.PAID
                    )
                    else -> GateDecision.Allow(candidate, CostStatus.PAID)
                }
            }
            CostStatus.UNKNOWN -> {
                if (ctx.policy.allowUnknownCostModels && !ctx.strictFreeEnabled) {
                    GateDecision.Allow(candidate, CostStatus.UNKNOWN)
                } else {
                    GateDecision.Deny(
                        reason = DenyReason.UNKNOWN_COST_BLOCKED,
                        detail = "Cost evidence is unknown. Pricing approval required.",
                        status = CostStatus.UNKNOWN
                    )
                }
            }
        }
    }
}
