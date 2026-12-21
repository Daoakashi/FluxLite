package com.daoakashi.fluxlite.securite

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * « Clé du téléphone + empreinte » : double authentification sans code à recopier.
 *
 * Une paire de clés EC P-256 est créée dans le coffre matériel d'Android (Keystore, souvent une puce sécurisée).
 * La clé privée ne sort jamais du téléphone et ne peut signer qu'après une empreinte (ou le visage) reconnue.
 * Le PC Flux garde la clé publique ; à la connexion il envoie un défi à usage unique que le téléphone signe.
 * Une clé par serveur et par compte. Si une nouvelle empreinte est ajoutée au téléphone, Android invalide la clé :
 * il faut alors se connecter avec un autre moyen (code de secours…) et réactiver la clé.
 */
object CleTelephone {
    private const val MAGASIN = "AndroidKeyStore"

    class Annulee : Exception("Vérification annulée.")

    /** Android 11 et plus : empreinte « forte » liée à chaque signature. */
    fun prise(contexte: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val bm = contexte.getSystemService(BiometricManager::class.java) ?: return false
        return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun pourquoiIndisponible(contexte: Context): String = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R -> "Demande Android 11 ou plus récent."
        else -> "Enregistrez d'abord une empreinte (ou votre visage) dans les réglages d'Android."
    }

    /** Nom de la clé : un serveur (sa clé) et un compte (son mail). */
    fun alias(cleServeur: String, mail: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest("$cleServeur|${mail.trim().lowercase()}".toByteArray())
        return "fluxlite-2fa-" + h.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun magasin() = KeyStore.getInstance(MAGASIN).apply { load(null) }

    fun existe(alias: String): Boolean = runCatching { magasin().containsAlias(alias) }.getOrDefault(false)

    fun supprimer(alias: String) {
        runCatching { magasin().deleteEntry(alias) }
    }

    /** Crée (ou recrée) la clé et renvoie sa clé publique (SubjectPublicKeyInfo, base64). */
    fun creer(alias: String): String {
        supprimer(alias)
        val gen = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, MAGASIN)
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                }
            }
            .build()
        gen.initialize(spec)
        return Base64.encodeToString(gen.generateKeyPair().public.encoded, Base64.NO_WRAP)
    }

    fun clePublique(alias: String): String? = runCatching {
        Base64.encodeToString(magasin().getCertificate(alias).publicKey.encoded, Base64.NO_WRAP)
    }.getOrNull()

    /** Même empreinte courte que le PC Flux : 16 premiers caractères du SHA-256 de la clé publique. */
    fun empreinte(alias: String): String? = runCatching {
        val brut = magasin().getCertificate(alias).publicKey.encoded
        MessageDigest.getInstance("SHA-256").digest(brut).joinToString("") { "%02x".format(it) }.take(16)
    }.getOrNull()

    /**
     * Demande l'empreinte puis signe le message. Renvoie la signature (DER, base64).
     * @throws Annulee si la personne annule ; une autre exception si la clé est invalidée.
     */
    suspend fun signer(contexte: Context, alias: String, message: String, titre: String, sousTitre: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) throw IllegalStateException(pourquoiIndisponible(contexte))
        val signature = Signature.getInstance("SHA256withECDSA")
        try {
            signature.initSign(magasin().getKey(alias, null) as PrivateKey)
        } catch (e: KeyPermanentlyInvalidatedException) {
            supprimer(alias)
            throw IllegalStateException("La clé de ce téléphone n'est plus valable (empreintes modifiées). " +
                "Connectez-vous avec un autre moyen, puis réactivez-la dans Compte › Sécurité.")
        }
        return suspendCancellableCoroutine { suite ->
            val annulation = CancellationSignal()
            suite.invokeOnCancellation { annulation.cancel() }
            val invite = BiometricPrompt.Builder(contexte)
                .setTitle(titre)
                .setSubtitle(sousTitre)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButton("Annuler", contexte.mainExecutor) { _, _ ->
                    if (suite.isActive) suite.resumeWithException(Annulee())
                }
                .build()
            invite.authenticate(BiometricPrompt.CryptoObject(signature), annulation, contexte.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) {
                        try {
                            val s = r.cryptoObject?.signature ?: signature
                            s.update(message.toByteArray())
                            if (suite.isActive) suite.resume(Base64.encodeToString(s.sign(), Base64.NO_WRAP))
                        } catch (e: Exception) {
                            if (suite.isActive) suite.resumeWithException(e)
                        }
                    }

                    override fun onAuthenticationError(code: Int, texte: CharSequence) {
                        if (!suite.isActive) return
                        val annule = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                            code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        suite.resumeWithException(if (annule) Annulee() else IllegalStateException(texte.toString()))
                    }
                })
        }
    }
}
