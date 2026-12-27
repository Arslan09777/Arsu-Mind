package app.arsumind.android.domain

/**
 * Deterministic failure & fallback policy:
 * - Max 3 attempts per turn
 * - Never repeat a visited route
 * - Never retry after Stop or after output tokens were already emitted
 * - Never auto-fallback in Manual mode
 * - Never rotate keys to bypass 429 limits; only approved alternate routes in Auto pre-output
 */
object RetryPolicy {
    fun shouldFallback(
        error: NormalizedApiError,
        isAutoMode: Boolean,
        stoppedByUser: Boolean,
        hasEmittedOutput: Boolean,
        attemptCount: Int,
        maxAttempts: Int = Constants.MAX_ATTEMPTS_PER_TURN
    ): Boolean {
        if (stoppedByUser) return false
        if (hasEmittedOutput) return false
        if (!isAutoMode) return false
        if (attemptCount >= maxAttempts) return false

        return when (error.kind) {
            ApiErrorKind.RATE_LIMITED_429,
            ApiErrorKind.SERVER_5XX,
            ApiErrorKind.TIMEOUT -> true
            ApiErrorKind.UNAUTHORIZED_401,
            ApiErrorKind.FORBIDDEN_403,
            ApiErrorKind.INVALID_INPUT_400,
            ApiErrorKind.PAYLOAD_TOO_LARGE_413,
            ApiErrorKind.SAFETY_REFUSAL,
            ApiErrorKind.OFFLINE,
            ApiErrorKind.CANCELLED,
            ApiErrorKind.INCOMPLETE_STREAM,
            ApiErrorKind.REDIRECT_BLOCKED,
            ApiErrorKind.POLICY_BLOCKED,
            ApiErrorKind.INTERNAL_ERROR,
            ApiErrorKind.UNKNOWN -> false
        }
    }

    fun computeCooldownMillis(error: NormalizedApiError, nowMillis: Long): Long? {
        if (error.kind != ApiErrorKind.RATE_LIMITED_429) return null
        val waitSec = error.retryAfterSeconds?.coerceIn(5L, 3600L) ?: 60L
        return nowMillis + waitSec * 1000L
    }
}
