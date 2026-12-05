package com.daoakashi.fluxlite.ios

import com.daoakashi.fluxlite.maintenantMs
import com.daoakashi.fluxlite.net.AdresseRelais
import com.daoakashi.fluxlite.net.CleServeur
import com.daoakashi.fluxlite.net.ErreurApi
import com.daoakashi.fluxlite.net.ErreurReseau
import com.daoakashi.fluxlite.net.MESSAGE_CLE_INCORRECTE
import com.daoakashi.fluxlite.net.ReponseHttp
import com.daoakashi.fluxlite.net.Reseau
import com.daoakashi.fluxlite.net.Serveur
import com.daoakashi.fluxlite.net.Transport
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSLock
import platform.Foundation.create
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// --- NSData <-> ByteArray --------------------------------------------------------------------------------------
@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
fun ByteArray.versNSData(): NSData = if (isEmpty()) NSData() else usePinned {
    NSData.create(bytes = it.addressOf(0), length = size.toULong())
}

@OptIn(ExperimentalForeignApi::class)
fun NSData.versOctets(): ByteArray {
    val n = length.toInt()
    if (n == 0) return ByteArray(0)
    return ByteArray(n).also { o -> o.usePinned { memcpy(it.addressOf(0), bytes, length) } }
}

/**
 * Réseau iOS : même logique qu'Android (Relais.java), le système fournissant les briques (Natif).
 *  1. sur le réseau du PC Flux : connexion directe (essai court, échec retenu 2 minutes) ;
 *  2. sinon : relais du serveur Flux (WebSocket), par une boucle locale 127.0.0.1 ;
 *  dans les deux cas, TLS avec la clé du PC Flux épinglée (vérifiée en Kotlin, voir CleServeur).
 */
class ReseauIos(private val natif: Natif) : Reseau {
    private var propre: AdresseRelais? = null
    private var site: AdresseRelais? = null
    private val echecs = HashMap<String, Long>()      // « hôte:port » -> heure du dernier échec en direct
    private val directOk = HashMap<String, Long>()    // « hôte:port » -> heure du dernier essai réussi
    private val routes = HashMap<String, String>()
    private val ponts = HashMap<String, Int>()        // « relais|clé » -> port local
    private var ecouteur: ((String, String) -> Unit)? = null
    private val verrou = NSLock()   // les requêtes arrivent de plusieurs fils

    private inline fun <T> sous(bloc: () -> T): T {
        verrou.lock()
        try {
            return bloc()
        } finally {
            verrou.unlock()
        }
    }

    override fun transport(serveur: Serveur): Transport = TransportIos(serveur, this, natif)

    override fun definirRelais(propre: String?, site: String?) {
        if (propre != null) this.propre = AdresseRelais.lire(propre)
        if (site != null) this.site = AdresseRelais.lire(site)
    }

    fun actif(): AdresseRelais? = propre ?: site
    override fun relaisActif(): String? = actif()?.toString()
    override fun route(cle: String): String = sous { routes[cle].orEmpty() }

    override fun oublierEchecs() = sous { echecs.clear(); directOk.clear() }

    override fun ecouterRoutes(rappel: (String, String) -> Unit) {
        ecouteur = rappel
    }

    fun noterRoute(cle: String, route: String) {
        val change = sous { (routes[cle] != route).also { routes[cle] = route } }
        if (change) runCatching { ecouteur?.invoke(cle, route) }
    }

    fun noterEchecDirect(cleDirecte: String) = sous {
        echecs[cleDirecte] = maintenantMs()
        directOk.remove(cleDirecte)
    }

    /** Base de l'API pour ce serveur : directe ou par la boucle locale du relais. (base, route) */
    suspend fun base(serveur: Serveur, forcerRelais: Boolean = false): Pair<String, String> {
        val relais = actif()
        val hote = serveur.hote
        val cleDirecte = "$hote:${serveur.port}"
        val h = if (':' in hote && !hote.startsWith("[")) "[$hote]" else hote
        val direct = "https://$h:${serveur.port}/api/v1"
        if (relais == null || !relais.ws) {
            if (hote.isBlank()) throw ErreurReseau("Ce PC Flux n'a pas d'adresse sur ce réseau et aucun relais " +
                    "Internet n'est connu pour l'instant.")
            return direct to "direct"
        }
        if (!forcerRelais && hote.isNotBlank() && directPermis(cleDirecte)) {
            val recent = sous { directOk[cleDirecte] }?.let { maintenantMs() - it < 30_000L } == true
            if (recent || sonder(hote, serveur.port)) {
                sous { directOk[cleDirecte] = maintenantMs(); echecs.remove(cleDirecte) }
                return direct to "direct"
            }
            noterEchecDirect(cleDirecte)
        }
        val port = pont(relais, serveur.cle)
        return "https://127.0.0.1:$port/api/v1" to "internet"
    }

    private fun directPermis(cleDirecte: String): Boolean = sous {
        val echec = echecs[cleDirecte] ?: return@sous true
        val maintenant = maintenantMs()
        if (maintenant - echec <= 120_000L) return@sous false
        echecs[cleDirecte] = maintenant   // un seul nouvel essai à la fois, les autres passent par Internet
        true
    }

    private suspend fun sonder(hote: String, port: Int): Boolean = suspendCancellableCoroutine { suite ->
        natif.sonder(hote, port, 2500) { ok -> if (suite.isActive) suite.resume(ok) }
    }

    private suspend fun pont(relais: AdresseRelais, cle: String): Int {
        val cleCache = "$relais|$cle"
        sous { ponts[cleCache] }?.let { return it }
        val port = suspendCancellableCoroutine { suite ->
            natif.ouvrirPont(relais.toString(), cle) { port, erreur ->
                if (!suite.isActive) return@ouvrirPont
                if (port > 0) suite.resume(port)
                else suite.resumeWithException(ErreurReseau(erreur ?: "Le relais Flux est injoignable.", relais = true))
            }
        }
        sous { ponts[cleCache] = port }
        return port
    }

    /** Le pont local ne répond plus (appli revenue au premier plan, réseau changé) : en rouvrir un. */
    fun oublierPont(cle: String) = sous {
        ponts.keys.filter { it.endsWith("|$cle") }.forEach { ponts.remove(it) }
    }
}

/** HTTPS vers un PC Flux sur iOS. */
class TransportIos(private val serveur: Serveur, private val reseau: ReseauIos, private val natif: Natif) : Transport {
    /** Vérification de la clé du PC Flux sur le certificat présenté (DER). */
    private val verifier: (NSData) -> Boolean = { der ->
        val vue = CleServeur.depuisCertificatDer(der.versOctets())
        vue != null && CleServeur.egales(vue, serveur.cle)
    }

    private class Echec(val texte: String, val cle: Boolean) : Exception(texte)

    private suspend fun unAppel(base: String, methode: String, chemin: String, entetes: Map<String, String>,
                                corps: String?, delai: Int): ReponseHttp = suspendCancellableCoroutine { suite ->
        val appel = natif.requete(base + chemin, methode, entetes, corps?.encodeToByteArray()?.versNSData(),
            delai.toDouble(), verifier) { code, donnees, erreur, cleRefusee ->
            if (!suite.isActive) return@requete
            if (erreur != null || cleRefusee) suite.resumeWithException(Echec(erreur ?: MESSAGE_CLE_INCORRECTE, cleRefusee))
            else suite.resume(ReponseHttp(code, donnees?.versOctets() ?: ByteArray(0)))
        }
        suite.invokeOnCancellation { appel.annuler() }
    }

    override suspend fun appel(methode: String, chemin: String, entetes: Map<String, String>, corps: String?,
                               delaiLecture: Int): ReponseHttp {
        val (base, route) = reseau.base(serveur)
        try {
            val r = unAppel(base, methode, chemin, entetes, corps, delaiLecture)
            reseau.noterRoute(serveur.cle, route)
            return r
        } catch (e: Echec) {
            if (e.cle) throw ErreurReseau(MESSAGE_CLE_INCORRECTE, cleIncorrecte = true)
            // Échec en direct (WiFi quitté) : une seconde chance par Internet, si un relais est connu.
            if (route == "direct" && reseau.actif()?.ws == true) {
                reseau.noterEchecDirect("${serveur.hote}:${serveur.port}")
                val (base2, route2) = reseau.base(serveur, forcerRelais = true)
                try {
                    val r = unAppel(base2, methode, chemin, entetes, corps, delaiLecture)
                    reseau.noterRoute(serveur.cle, route2)
                    return r
                } catch (e2: Echec) {
                    if (e2.cle) throw ErreurReseau(MESSAGE_CLE_INCORRECTE, cleIncorrecte = true)
                    reseau.oublierPont(serveur.cle)
                    throw ErreurReseau("Serveur injoignable, ni sur ce réseau ni par Internet. Vérifiez votre " +
                            "connexion, et que le PC Flux est allumé.")
                }
            }
            if (route == "internet") reseau.oublierPont(serveur.cle)
            throw ErreurReseau(e.texte)
        }
    }

    override fun flux(chemin: String, entetes: Map<String, String>): Flow<ByteArray> = callbackFlow {
        val (base, route) = reseau.base(serveur)
        val appel = natif.flux(base + chemin, entetes, verifier, { morceau ->
            trySend(morceau.versOctets())
        }) { code, erreur, cleRefusee ->
            when {
                cleRefusee -> close(ErreurReseau(MESSAGE_CLE_INCORRECTE, cleIncorrecte = true))
                erreur != null -> {
                    if (route == "direct") reseau.noterEchecDirect("${serveur.hote}:${serveur.port}")
                    else reseau.oublierPont(serveur.cle)
                    close(ErreurReseau(erreur))
                }
                code >= 400 -> close(ErreurApi(code, "Erreur $code"))
                else -> close()
            }
        }
        reseau.noterRoute(serveur.cle, route)
        awaitClose { appel.annuler() }
    }
}
