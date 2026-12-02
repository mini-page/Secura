package com.secura.unitcalc.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

object BiometricHelper {

    private const val BIO_ONLY =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK

    private const val BIO_OR_CREDENTIAL =
        BIO_ONLY or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun isAvailable(activity: FragmentActivity): Boolean {
        return try {
            val mgr = BiometricManager.from(activity)
            mgr.canAuthenticate(BIO_ONLY) == BiometricManager.BIOMETRIC_SUCCESS ||
                mgr.canAuthenticate(BIO_OR_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String = "Identity Verification",
        subtitle: String = "Confirm biometric or device lock",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val mgr = BiometricManager.from(activity)
            val bioReady = mgr.canAuthenticate(BIO_ONLY) == BiometricManager.BIOMETRIC_SUCCESS
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        onError(errString.toString())
                    }
                }
            )
            val builder = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
            if (bioReady) {
                builder.setAllowedAuthenticators(BIO_ONLY)
                builder.setNegativeButtonText("Cancel")
            } else {
                // Note: BiometricPrompt requires omitting setNegativeButtonText when DEVICE_CREDENTIAL is enabled
                builder.setAllowedAuthenticators(BIO_OR_CREDENTIAL)
            }
            prompt.authenticate(builder.build())
        } catch (e: Exception) {
            onError(e.message ?: "Biometric prompt unavailable")
        }
    }
}
