package com.bitdroid.bitvault

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.security.keystore.KeyPermanentlyInvalidatedException
import javax.crypto.Cipher

/*
 * Fingerprint / face unlock via the framework BiometricPrompt, bound to a Keystore key
 * (CryptoObject), so the vault key can only be opened by a real biometric match, not by a
 * "success" flag. Face works when the phone's face unlock is Class 3 (strong), like Pixel 8+.
 */
object Bio {
    fun available(c: Context): Boolean = runCatching {
        c.getSystemService(BiometricManager::class.java).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    sealed interface Result {
        class Ok(val cipher: Cipher) : Result
        object Cancelled : Result
        /** New fingerprint/face added since bitVault was set up: Android wipes the key. */
        object Invalidated : Result
        class Error(val msg: String) : Result
    }

    fun prompt(c: Context, encrypt: Boolean, iv: ByteArray?, title: String, subtitle: String, negative: String, onResult: (Result) -> Unit) {
        var fired = false
        val done: (Result) -> Unit = { r -> if (!fired) { fired = true; onResult(r) } }
        val cipher = try {
            Crypto.bioCipher(encrypt, iv)
        } catch (e: KeyPermanentlyInvalidatedException) {
            done(Result.Invalidated); return
        } catch (t: Throwable) {
            done(Result.Error(t.message ?: "Keystore error")); return
        }
        val prompt = BiometricPrompt.Builder(c)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setConfirmationRequired(false)
            .setNegativeButton(negative, c.mainExecutor) { _, _ -> done(Result.Cancelled) }
            .build()
        prompt.authenticate(BiometricPrompt.CryptoObject(cipher), CancellationSignal(), c.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val ci = result.cryptoObject?.cipher
                    if (ci != null) done(Result.Ok(ci)) else done(Result.Error("No cipher"))
                }
                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    if (code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
                        code == BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON) done(Result.Cancelled)
                    else done(Result.Error(msg.toString()))
                }
            })
    }
}
