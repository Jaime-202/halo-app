package com.lifedashboard.core.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Bloqueo opcional de la app con huella, cara o el PIN del móvil. */
object AppLock {

    /** Tras este tiempo en segundo plano se vuelve a pedir el desbloqueo. */
    const val RELOCK_AFTER_MS = 60_000L

    private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** null si se puede usar; si no, el motivo para enseñarlo en Ajustes. */
    fun unavailableReason(context: Context): String? =
        when (BiometricManager.from(context).canAuthenticate(AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Configura una huella o un bloqueo de pantalla en el móvil primero"
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Este móvil no tiene un bloqueo disponible"
            else -> "El bloqueo no está disponible en este móvil"
        }

    /** ¿Toca bloquear al volver? Puro, para poder probarlo. */
    fun shouldRelock(enabled: Boolean, backgroundSinceMs: Long, nowMs: Long): Boolean =
        enabled && backgroundSinceMs > 0 && nowMs - backgroundSinceMs >= RELOCK_AFTER_MS

    fun authenticate(
        activity: FragmentActivity,
        title: String = "Desbloquear Halo",
        onSuccess: () -> Unit,
        onFail: (String) -> Unit = {},
    ) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFail(errString.toString())
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Usa tu huella o el bloqueo del móvil")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        try { prompt.authenticate(info) } catch (e: Exception) { onFail(e.message ?: "No disponible") }
    }
}
