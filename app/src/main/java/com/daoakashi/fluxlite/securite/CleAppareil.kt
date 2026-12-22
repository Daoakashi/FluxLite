package com.daoakashi.fluxlite.securite

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.daoakashi.fluxlite.data.Coffre
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Clé de CET appareil (EC P-256), créée une fois dans le coffre matériel d'Android.
 *
 * Le serveur Flux lie chaque laissez-passer à cette clé : un laissez-passer copié ne sert à rien sur un autre
 * téléphone, car le PC Flux demande à l'appareil de signer un défi à chaque connexion. Pas d'empreinte demandée :
 * la connexion au PC doit pouvoir se refaire seule (service d'alertes, redémarrage du PC).
 * Si le coffre matériel est indisponible (rare), la clé est gardée chiffrée dans les préférences de l'appli.
 */
object CleAppareil {
    private const val ALIAS = "fluxlite-appareil"
    private const val MAGASIN = "AndroidKeyStore"
    private const val PREFS = "cle_appareil"

    @Volatile private var logiciel: Pair<PrivateKey, PublicKey>? = null

    private fun materiel(): Pair<PrivateKey, PublicKey>? = runCatching {
        val ks = KeyStore.getInstance(MAGASIN).apply { load(null) }
        if (!ks.containsAlias(ALIAS)) {
            val gen = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, MAGASIN)
            gen.initialize(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build())
            gen.generateKeyPair()
        }
        (ks.getKey(ALIAS, null) as PrivateKey) to ks.getCertificate(ALIAS).publicKey
    }.getOrNull()

    private fun logicielle(contexte: Context): Pair<PrivateKey, PublicKey> {
        logiciel?.let { return it }
        val p = contexte.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val kf = KeyFactory.getInstance("EC")
        val stocke = p.getString("privee", null)?.let { runCatching { Coffre.dechiffrer(it) }.getOrNull() }
        val paire = if (stocke != null && p.getString("publique", null) != null) {
            kf.generatePrivate(PKCS8EncodedKeySpec(Base64.decode(stocke, Base64.NO_WRAP))) to
                kf.generatePublic(java.security.spec.X509EncodedKeySpec(Base64.decode(p.getString("publique", ""), Base64.NO_WRAP)))
        } else {
            val g = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            p.edit().putString("privee", Coffre.chiffrer(Base64.encodeToString(g.private.encoded, Base64.NO_WRAP)))
                .putString("publique", Base64.encodeToString(g.public.encoded, Base64.NO_WRAP)).apply()
            g.private to g.public
        }
        logiciel = paire
        return paire
    }

    private fun paire(contexte: Context) = materiel() ?: logicielle(contexte)

    /** Clé publique (SubjectPublicKeyInfo, base64) : envoyée au serveur Flux à la connexion du compte. */
    fun publique(contexte: Context): String = Base64.encodeToString(paire(contexte).second.encoded, Base64.NO_WRAP)

    /** Signature ECDSA-SHA256 (DER, base64) d'un défi du PC Flux. */
    fun signer(contexte: Context, message: String): String {
        val s = Signature.getInstance("SHA256withECDSA")
        s.initSign(paire(contexte).first)
        s.update(message.toByteArray())
        return Base64.encodeToString(s.sign(), Base64.NO_WRAP)
    }
}
