package app.arsumind.android.core.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages app lock state with 1-minute background timeout.
 * Uses BiometricPrompt with DEVICE_CREDENTIAL fallback.
 */
class AppLockManager(
    private val timeoutMillis: Long = 60_000L
) {
    private var backgroundedAtMillis: Long? = null

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    fun onAppBackgrounded(nowMillis: Long = System.currentTimeMillis()) {
        backgroundedAtMillis = nowMillis
    }

    fun onAppForegrounded(lockEnabled: Boolean, nowMillis: Long = System.currentTimeMillis()) {
        if (!lockEnabled) {
            _isLocked.value = false
            backgroundedAtMillis = null
            return
        }
        val bgAt = backgroundedAtMillis
        if (bgAt != null && nowMillis - bgAt >= timeoutMillis) {
            _isLocked.value = true
        }
        backgroundedAtMillis = null
    }

    fun lockNow() {
        _isLocked.value = true
    }

    fun unlock() {
        _isLocked.value = false
    }

    fun enforceInitialLock(lockEnabled: Boolean) {
        if (lockEnabled) _isLocked.value = true
    }

    fun canAuthenticate(activity: FragmentActivity): Boolean {
        val manager = BiometricManager.from(activity)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        return manager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun promptUnlock(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (!canAuthenticate(activity)) {
            onError("No biometric or device lock screen configured.")
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlock()
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }
}
