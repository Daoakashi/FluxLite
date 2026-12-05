package com.daoakashi.fluxlite

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.daoakashi.fluxlite.data.Reglages
import com.daoakashi.fluxlite.net.AdresseRelais
import com.daoakashi.fluxlite.net.Api
import com.daoakashi.fluxlite.net.Plateforme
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

/**
 * Cœur de l'application, commun à Android et iOS : réglages, sessions, accès aux PC Flux.
 * Créé une seule fois au démarrage, après Plateforme.installer(…).
 */
class Appli(magasin: DataStore<Preferences>) {
    val reglages = Reglages(magasin)

    /** Portée qui survit aux écrans (envois au serveur, enregistrements). */
    val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Signalé quand le serveur refuse la session (expirée, compte suspendu) : l'interface revient à la connexion. */
    val sessionPerdue = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Chemin de la dernière connexion au PC Flux : « direct » (même réseau) ou « internet » (relais Flux). */
    val route = MutableStateFlow("")

    private var relaisLus = false

    init {
        instance = this
        Plateforme.reseau.ecouterRoutes { _, r -> route.value = r }
        // Adresses du relais : celles déjà connues tout de suite, puis l'adresse publiée sur le site.
        portee.launch {
            reglages.etat.map { it.relais to it.relaisSite }.distinctUntilChanged().collect { (propre, site) ->
                Plateforme.reseau.definirRelais(propre, site)
                relaisLus = true
            }
        }
        portee.launch { chargerRelaisSite() }
    }

    /** Lit l'adresse du relais publiée sur le site de Flux (relais.json) et la garde pour les prochains démarrages. */
    private suspend fun chargerRelaisSite() {
        val brut = Plateforme.services.lireUrl("${InfosAppli.site}/relais.json") ?: return  // garder la dernière connue
        val texte = runCatching {
            val o = Json.parseToJsonElement(brut).jsonObject
            if (o["actif"]?.jsonPrimitive?.booleanOrNull == false) return@runCatching ""
            // « url » : relais du serveur Flux sur Cloudflare (wss://…)
            AdresseRelais.lire(o["url"]?.jsonPrimitive?.contentOrNull)?.let { return@runCatching it.toString() }
            val hote = o["hote"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val port = o["port"]?.jsonPrimitive?.intOrNull ?: AdresseRelais.PORT_DEFAUT
            AdresseRelais.lire(if (hote.isEmpty()) "" else if (hote.contains(':')) "[$hote]:$port" else "$hote:$port")
                ?.toString().orEmpty()
        }.getOrNull() ?: return
        if (texte != reglages.maintenant().relaisSite) reglages.relaisSite(texte)
        Plateforme.reseau.definirRelais(site = texte)
    }

    /** Client connecté au serveur enregistré, ou null si pas encore appairé / connecté. */
    suspend fun api(): Api? {
        val e = reglages.maintenant()
        val s = e.serveur ?: return null
        val j = e.jeton ?: return null
        if (!relaisLus) {  // veille lancée au démarrage du téléphone : adresses du relais pas encore lues
            Plateforme.reseau.definirRelais(e.relais, e.relaisSite)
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

    companion object {
        lateinit var instance: Appli
            private set
    }
}
