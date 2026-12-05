package com.daoakashi.fluxlite.net

import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/** Clé depuis un certificat Java (Android). */
fun CleServeur.depuisCertificat(cert: X509Certificate): String = depuisSpki(cert.publicKey.encoded)

/** Levée quand le serveur présente une autre clé que celle enregistrée. */
class CleIncorrecte(val cleVue: String) :
    CertificateException("La clé présentée par le serveur ne correspond pas à la clé enregistrée.")

/** Ne fait confiance qu'au serveur dont la clé publique correspond à la clé enregistrée. */
class ConfianceEpinglee(private val cle: String) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val certificat = chain?.firstOrNull() ?: throw CertificateException("Aucun certificat présenté.")
        val vue = CleServeur.depuisCertificat(certificat)
        if (!MessageDigest.isEqual(vue.toByteArray(), cle.toByteArray())) throw CleIncorrecte(vue)
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Non utilisé.")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
