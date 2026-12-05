package com.daoakashi.fluxlite.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Adresse HTTPS de l'API d'un PC Flux. */
val Serveur.base get() = hote.ifBlank { Relais.HOTE_INTERNET }.let { h ->
    "https://${if (h.contains(':') && !h.startsWith("[")) "[$h]" else h}:$port/api/v1"
}

/**
 * Résolution des noms : si le nom du PC Flux est inconnu ici (hors de son réseau, ou appairé sans adresse locale),
 * on rend une adresse vide ; la socket (voir Relais) passe alors directement par le relais Internet.
 */
object DnsFlux : Dns {
    override fun lookup(hostname: String): List<InetAddress> = try {
        if (hostname == Relais.HOTE_INTERNET) throw UnknownHostException(hostname)
        Dns.SYSTEM.lookup(hostname)
    } catch (e: UnknownHostException) {
        if (Relais.actif() == null) throw e
        listOf(InetAddress.getByAddress(hostname, ByteArray(4)))
    }
}

private fun Throwable.cause(test: (Throwable) -> Boolean): Throwable? {
    var c: Throwable? = this
    var n = 0
    while (c != null && n++ < 10) {
        if (test(c)) return c
        c = c.cause
    }
    return null
}

/** Erreur Java (OkHttp, relais, TLS) -> message clair pour l'utilisateur. */
fun erreurReseau(e: Throwable): Throwable {
    if (e is ErreurApi || e is ErreurReseau || e is kotlinx.coroutines.CancellationException) return e
    if (e.cause { it is CleIncorrecte } != null) return ErreurReseau(MESSAGE_CLE_INCORRECTE, cleIncorrecte = true)
    (e.cause { it is Relais.ErreurRelais } as? Relais.ErreurRelais)?.let {
        return ErreurReseau(it.message ?: "Le relais Flux refuse la connexion.", relais = true)
    }
    val message = when (e) {
        is UnknownHostException -> "Adresse introuvable. Vérifiez l'adresse du serveur."
        is ConnectException -> if (Relais.actif() != null) "Serveur injoignable, ni sur ce réseau ni par Internet. " +
            "Vérifiez votre connexion, et que le PC Flux est allumé." else "Serveur injoignable. Le PC Flux est-il " +
            "allumé, le serveur FluxLite activé, et êtes-vous sur le même réseau ?"
        is SocketTimeoutException -> "Le serveur ne répond pas (délai dépassé)."
        is SSLException -> "Connexion sécurisée impossible avec ce serveur."
        is IOException -> "Problème de réseau : ${e.message ?: "connexion interrompue"}"
        else -> return e
    }
    return ErreurReseau(message)
}

/** HTTPS vers un PC Flux avec OkHttp : clé épinglée, réseau local ou relais (Relais.java, PontWs.java). */
class TransportAndroid(private val serveur: Serveur) : Transport {
    private val client: OkHttpClient = clientEpingle(serveur.cle)
    private val clientLong by lazy { client.newBuilder().readTimeout(75, TimeUnit.SECONDS).build() }
    private val clientFlux by lazy { client.newBuilder().readTimeout(25, TimeUnit.SECONDS).build() }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun clientEpingle(cle: String): OkHttpClient {
            val confiance = ConfianceEpinglee(cle)
            val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(confiance), SecureRandom()) }
            return OkHttpClient.Builder()
                // Chemin choisi à chaque connexion : réseau local, sinon Internet par le relais Flux (Relais.java).
                .socketFactory(Relais.Fabrique(cle))
                .dns(DnsFlux)
                .sslSocketFactory(ssl.socketFactory, confiance)
                // Le nom d'hôte importe peu : l'identité du serveur est prouvée par sa clé (épinglage).
                .hostnameVerifier { _, _ -> true }
                .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    private fun requete(chemin: String, entetes: Map<String, String>) = Request.Builder().url(serveur.base + chemin).apply {
        for ((k, v) in entetes) if (!k.equals("Content-Type", ignoreCase = true)) header(k, v)
    }

    override suspend fun appel(methode: String, chemin: String, entetes: Map<String, String>, corps: String?,
                               delaiLecture: Int): ReponseHttp {
        val c = if (delaiLecture > 20) clientLong else client
        val b = corps?.toRequestBody(JSON) ?: if (methode == "GET") null else ByteArray(0).toRequestBody(JSON)
        val appel = c.newCall(requete(chemin, entetes).method(methode, b).build())
        return suspendCancellableCoroutine { suite ->
            suite.invokeOnCancellation { appel.cancel() }
            appel.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = suite.resumeWithException(erreurReseau(e))
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val r = response.use { ReponseHttp(it.code, it.body?.bytes() ?: ByteArray(0)) }
                        suite.resume(r)
                    } catch (e: Exception) {
                        suite.resumeWithException(erreurReseau(e))
                    }
                }
            })
        }
    }

    override fun flux(chemin: String, entetes: Map<String, String>): Flow<ByteArray> = callbackFlow {
        val appel = clientFlux.newCall(requete(chemin, entetes).get().build())
        val lecture = launch(Dispatchers.IO) {
            try {
                appel.execute().use { r ->
                    if (!r.isSuccessful) throw ErreurApi(r.code, "Erreur ${r.code}")
                    val source = r.body!!.byteStream()
                    val tampon = ByteArray(64 * 1024)
                    while (isActive) {
                        val n = source.read(tampon)
                        if (n < 0) break
                        if (n > 0) send(tampon.copyOf(n))
                    }
                }
                close()
            } catch (e: Exception) {
                close(erreurReseau(e))
            }
        }
        awaitClose {
            appel.cancel()
            lecture.cancel()
        }
    }.flowOn(Dispatchers.IO)
}

/** Réseau Android : relais et routes gardés par Relais.java (aussi utilisé par les sockets). */
object ReseauAndroid : Reseau {
    override fun transport(serveur: Serveur): Transport = TransportAndroid(serveur)

    override fun definirRelais(propre: String?, site: String?) {
        propre?.let { Relais.definirPropre(it) }
        site?.let { Relais.definirSite(it) }
    }

    override fun relaisActif(): String? = Relais.actif()?.toString()
    override fun route(cle: String): String = Relais.route(cle)
    override fun oublierEchecs() = Relais.oublierEchecs()
    override fun ecouterRoutes(rappel: (String, String) -> Unit) = Relais.definirEcouteur { c, r -> rappel(c, r) }
}
