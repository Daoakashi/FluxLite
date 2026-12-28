package com.daoakashi.fluxlite

import com.daoakashi.fluxlite.net.ApiCentral
import com.daoakashi.fluxlite.net.ErreurApi
import com.daoakashi.fluxlite.securite.CleAppareil
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import com.daoakashi.fluxlite.data.Reglages
import com.daoakashi.fluxlite.net.Api
import com.daoakashi.fluxlite.net.Relais
import com.daoakashi.fluxlite.notif.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class FluxLiteApp : Application() {
    lateinit var reglages: Reglages
        private set

    /** Portée qui survit aux écrans (envois au serveur, enregistrements). */
    val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Signalé quand le serveur refuse la session (expirée, compte suspendu) : l'interface revient à la connexion. */
    val sessionPerdue = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Chemin de la dernière connexion au PC Flux : « direct » (même réseau) ou « internet » (relais Flux). */
    val route = MutableStateFlow("")

    override fun onCreate() {
        super.onCreate()
        reglages = Reglages(this)
        Api.renouveleur = { cle, refuse ->
            kotlinx.coroutines.runBlocking { runCatching { ouvrirSession(cle, refuse) }.getOrNull() }
        }
        Notifications.creerCanaux(this)
        Relais.definirEcouteur { _, r -> route.value = r }
        // relais du serveur Flux : celui où les PC Flux 0.16 attendent (un serveur partagé ajouté tout seul n'a pas
        // encore annoncé le sien) ; suit l'adresse du serveur si elle est changée
        Relais.definirDefaut(relaisDuCentral(BuildConfig.CENTRAL_URL))
        portee.launch {
            reglages.etat.map { it.central }.distinctUntilChanged().collect { c ->
                Relais.definirDefaut(relaisDuCentral(c.ifBlank { BuildConfig.CENTRAL_URL }))
            }
        }
        // Adresses du relais : celles déjà connues tout de suite, puis l'adresse publiée sur le site.
        portee.launch {
            reglages.etat.map { e ->
                Triple(e.serveur?.cle to e.relais, e.autres.map { it.serveur.cle to it.relais }, e.relaisSite)
            }.distinctUntilChanged().collect { (courant, autres, site) ->
                courant.first?.let { Relais.definirPropre(it, courant.second) }   // chaque PC garde son relais
                for ((cle, r) in autres) Relais.definirPropre(cle, r)
                Relais.definirSite(site)
            }
        }
        portee.launch(Dispatchers.IO) { chargerRelaisSite() }
        // Retour sur un WiFi (ou changement de réseau) : on réessaie tout de suite le chemin direct.
        runCatching {
            getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) { Relais.oublierEchecs(); Api.oublierConnexions() }
                    override fun onLost(network: Network) { Relais.oublierEchecs(); Api.oublierConnexions() }
                })
        }
    }

    private fun relaisDuCentral(url: String): String =
        runCatching { "wss://" + java.net.URI(url.trim()).host + "/relais" }.getOrDefault("")

    /** Lit l'adresse du relais publiée sur le site de Flux (relais.json) et la garde pour les prochains démarrages. */
    private suspend fun chargerRelaisSite() {
        val texte = runCatching {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
            client.newCall(Request.Builder().url("${BuildConfig.SITE_URL}/relais.json").build()).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                val o = Json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                if (o["actif"]?.jsonPrimitive?.booleanOrNull == false) return@runCatching ""
                // « url » : relais du serveur Flux sur Cloudflare (wss://…)
                Relais.lire(o["url"]?.jsonPrimitive?.contentOrNull)?.let { return@runCatching it.toString() }
                val hote = o["hote"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                val port = o["port"]?.jsonPrimitive?.intOrNull ?: Relais.PORT_DEFAUT
                Relais.lire(if (hote.isEmpty()) "" else if (hote.contains(':')) "[$hote]:$port" else "$hote:$port")
                    ?.toString().orEmpty()
            }
        }.getOrNull() ?: return  // site injoignable : on garde la dernière adresse connue
        if (texte != reglages.maintenant().relaisSite) reglages.relaisSite(texte)
        Relais.definirSite(texte)
    }

    // --- FluxLite 2 : compte sur le serveur Flux et sessions par laissez-passer ----------------------------
    suspend fun adresseCentral(): String = reglages.maintenant().central.ifBlank { BuildConfig.CENTRAL_URL }

    /** Client du serveur Flux avec la session du compte (ou sans, pour l'inscription et la connexion). */
    suspend fun central(avecCompte: Boolean = true): ApiCentral {
        val e = reglages.maintenant()
        if (avecCompte && e.compteJeton == null) throw ErreurApi(401, "Connectez-vous à votre compte Flux.", "session")
        return ApiCentral(adresseCentral(), if (avecCompte) e.compteJeton else null)
    }

    private val verrouSession = Mutex()
    @Volatile var idsMachines: Map<String, Int> = emptyMap()

    /** Laissez-passer pour l'enregistreur `cle` : demandé au serveur Flux, ou le dernier reçu (sans Internet, 24 h). */
    suspend fun laissezPasser(cle: String): String {
        val c = central()
        try {
            val id = idsMachines[cle] ?: c.moi().machines.also { l -> idsMachines = l.associate { it.cle to it.id } }
                .firstOrNull { it.cle == cle }?.id
                ?: throw ErreurApi(403, "Vous n'avez pas encore accès à cet enregistreur.", "non_membre")
            val lp = c.laissezPasser(id)
            reglages.enregistrerPasse(cle, lp.laissezPasser, lp.expireLe)
            return lp.laissezPasser
        } catch (e: java.io.IOException) {
            val (lp, exp) = reglages.passe(cle) ?: throw e
            if (exp * 1000 < System.currentTimeMillis()) throw e
            return lp
        } catch (e: ErreurApi) {
            if (e.code == 401 && e.statut == "session" && reglages.maintenant().compteJeton != null) {
                reglages.oublierCompte()
                sessionPerdue.tryEmit("Votre session Flux a expiré : reconnectez-vous.")
            }
            if (e.code == 403) { reglages.enregistrerPasse(cle, null); idsMachines = idsMachines - cle }
            throw e
        }
    }

    /**
     * Ouvre (ou rouvre) la session sur le PC Flux `cle` : laissez-passer + défi signé par la clé de l'appareil.
     * jetonRefuse : jeton que le PC vient de refuser (si un autre fil a déjà renouvelé, on rend le nouveau).
     */
    suspend fun ouvrirSession(cle: String, jetonRefuse: String? = null): String = verrouSession.withLock {
        val e = reglages.maintenant()
        val estCourant = e.serveur?.cle == cle
        val actuel = if (estCourant) e.jeton else e.autres.firstOrNull { it.serveur.cle == cle }?.jeton
        if (jetonRefuse != null && actuel != null && actuel != jetonRefuse) return@withLock actuel
        val s = if (estCourant) e.serveur else e.autres.firstOrNull { it.serveur.cle == cle }?.serveur
        s ?: throw ErreurApi(404, "Enregistreur inconnu sur ce téléphone.")
        if (Relais.actif() == null) Relais.definirSite(e.relaisSite)
        if (estCourant) Relais.definirPropre(cle, e.relais)
        else e.autres.firstOrNull { it.serveur.cle == cle }?.let { Relais.definirPropre(cle, it.relais) }
        val lp = laissezPasser(cle)
        val api = Api(s)
        val d = api.defi()
        val sig = CleAppareil.signer(this, "fluxlite-acces:${d.defi}:$cle")
        val r = api.connexionLaissezPasser(lp, CleAppareil.publique(this), d.defi, sig)
        val jeton = r.jeton ?: throw ErreurApi(500, "Réponse incomplète du PC Flux.")
        if (estCourant) reglages.enregistrerJeton(jeton) else reglages.majAutre(cle) { it.copy(jeton = jeton) }
        jeton
    }

    /** Client connecté au serveur enregistré, ou null si pas encore appairé / connecté. */
    suspend fun api(): Api? {
        val e = reglages.maintenant()
        val s = e.serveur ?: return null
        val j = e.jeton ?: return null
        if (Relais.actif() == null) {  // service lancé au démarrage du téléphone : adresses du relais pas encore lues
            Relais.definirPropre(s.cle, e.relais)
            Relais.definirSite(e.relaisSite)
        }
        return Api(s, j)
    }

    /** Client d'un PC Flux suivi (courant ou autre), ou null s'il n'a pas de session. */
    suspend fun apiDe(cle: String): Api? {
        val e = reglages.maintenant()
        if (cle.isEmpty() || e.serveur?.cle == cle) return api()
        val autre = e.autres.firstOrNull { it.serveur.cle == cle } ?: return null
        return Api(autre.serveur, autre.jeton ?: return null)
    }

    /** Pour un identifiant de caméra « clé|id » : le client de son serveur et l'identifiant à lui envoyer. */
    suspend fun apiPour(idCamera: String): Pair<Api, String>? {
        val i = idCamera.indexOf('|')
        if (i < 0) return api()?.let { it to idCamera }
        return apiDe(idCamera.substring(0, i))?.let { it to idCamera.substring(i + 1) }
    }
}
