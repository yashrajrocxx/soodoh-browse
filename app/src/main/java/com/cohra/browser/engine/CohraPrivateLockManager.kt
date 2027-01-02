package com.cohra.browser.engine

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure JVM-testable state machine governing Private-tab biometric/device-credential lock.
 *
 * Guarantees:
 * - Backgrounding (`onStop`) locks ONLY when `lockEnabled && hasPrivateTabs && !isChangingConfigurations`.
 * - Configuration changes (rotation, split-screen resize) NEVER lock.
 * - Zero Private tabs open NEVER locks, and closing the last Private tab immediately clears lock.
 * - Auto-prompt fires at most once per locked-surface entry so canceling the OS prompt never loops.
 */
class CohraPrivateLockPolicy {
    var isPrivateLocked: Boolean = false
        private set

    var hasAutoPromptedCurrentSurface: Boolean = false
        private set

    @Synchronized
    fun onActivityBackgrounded(
        lockEnabled: Boolean,
        hasPrivateTabs: Boolean,
        isChangingConfigurations: Boolean,
    ): Boolean {
        if (isChangingConfigurations) return isPrivateLocked
        if (lockEnabled && hasPrivateTabs) {
            isPrivateLocked = true
            hasAutoPromptedCurrentSurface = false
        } else if (!hasPrivateTabs) {
            isPrivateLocked = false
            hasAutoPromptedCurrentSurface = false
        }
        return isPrivateLocked
    }

    @Synchronized
    fun onPrivateTabsCountChanged(privateTabCount: Int): Boolean {
        if (privateTabCount <= 0) {
            isPrivateLocked = false
            hasAutoPromptedCurrentSurface = false
        }
        return isPrivateLocked
    }

    @Synchronized
    fun onLockSettingChanged(enabled: Boolean): Boolean {
        if (!enabled) {
            isPrivateLocked = false
            hasAutoPromptedCurrentSurface = false
        }
        return isPrivateLocked
    }

    @Synchronized
    fun onAuthSucceeded() {
        isPrivateLocked = false
        hasAutoPromptedCurrentSurface = false
    }

    @Synchronized
    fun shouldAutoPromptNow(viewingLockedPrivateSurface: Boolean): Boolean {
        if (!isPrivateLocked || !viewingLockedPrivateSurface) {
            if (!viewingLockedPrivateSurface) {
                hasAutoPromptedCurrentSurface = false
            }
            return false
        }
        if (hasAutoPromptedCurrentSurface) return false
        hasAutoPromptedCurrentSurface = true
        return true
    }

    @Synchronized
    fun resetAutoPromptGate() {
        hasAutoPromptedCurrentSurface = false
    }
}

/**
 * Coordinates Private-tab locking and Android's native platform [BiometricPrompt] (API 29+).
 * Works directly with `ComponentActivity` with zero extra Gradle dependencies.
 */
object CohraPrivateLockManager {
    private val policy = CohraPrivateLockPolicy()

    private val _isPrivateLocked = MutableStateFlow(false)
    val isPrivateLocked: StateFlow<Boolean> = _isPrivateLocked.asStateFlow()

    @Volatile
    private var activeCancellation: CancellationSignal? = null

    /**
     * Returns `true` only when the device has biometric authentication OR a PIN/pattern/password
     * screen lock enrolled.
     */
    fun canLockPrivateTabs(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val deviceSecure = runCatching { km?.isDeviceSecure == true }.getOrDefault(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(Context.BIOMETRIC_SERVICE) as? BiometricManager
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            val canBio = runCatching {
                bm?.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
            }.getOrDefault(false)
            return canBio || deviceSecure
        }
        return deviceSecure
    }

    fun onActivityBackgrounded(
        lockEnabled: Boolean,
        hasPrivateTabs: Boolean,
        isChangingConfigurations: Boolean,
    ) {
        val locked = policy.onActivityBackgrounded(
            lockEnabled = lockEnabled,
            hasPrivateTabs = hasPrivateTabs,
            isChangingConfigurations = isChangingConfigurations,
        )
        _isPrivateLocked.value = locked
    }

    fun onPrivateTabsCountChanged(privateTabCount: Int) {
        val locked = policy.onPrivateTabsCountChanged(privateTabCount)
        _isPrivateLocked.value = locked
    }

    fun onLockSettingChanged(enabled: Boolean) {
        val locked = policy.onLockSettingChanged(enabled)
        _isPrivateLocked.value = locked
    }

    fun shouldAutoPromptNow(viewingLockedPrivateSurface: Boolean): Boolean =
        policy.shouldAutoPromptNow(viewingLockedPrivateSurface)

    fun cancelActivePrompt() {
        runCatching { activeCancellation?.cancel() }
        activeCancellation = null
    }

    /**
     * Shows Android's native biometric / device-credential prompt.
     * - API 30+: uses `setAllowedAuthenticators(BIOMETRIC_STRONG or BIOMETRIC_WEAK or DEVICE_CREDENTIAL)`
     *   (never calls `setNegativeButton` alongside `DEVICE_CREDENTIAL`).
     * - API 29: uses `setDeviceCredentialAllowed(true)`.
     */
    fun authenticate(
        activity: Activity,
        title: String = "Unlock Private tabs",
        subtitle: String = "Verify to view your private session",
        onSuccess: () -> Unit,
        onCancelOrError: () -> Unit = {},
    ) {
        if (!canLockPrivateTabs(activity)) {
            policy.onAuthSucceeded()
            _isPrivateLocked.value = false
            onSuccess()
            return
        }
        cancelActivePrompt()
        val signal = CancellationSignal()
        activeCancellation = signal
        val executor = ContextCompat.getMainExecutor(activity)

        val builder = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setSubtitle(subtitle)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                if (activeCancellation === signal) activeCancellation = null
                policy.onAuthSucceeded()
                _isPrivateLocked.value = false
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                if (activeCancellation === signal) activeCancellation = null
                onCancelOrError()
            }

            override fun onAuthenticationFailed() {
                // System prompt remains open and handles retry feedback automatically.
            }
        }

        runCatching {
            builder.build().authenticate(signal, executor, callback)
        }.onFailure {
            if (activeCancellation === signal) activeCancellation = null
            onCancelOrError()
        }
    }
}
