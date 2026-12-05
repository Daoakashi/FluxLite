package com.daoakashi.fluxlite.net

import com.daoakashi.fluxlite.InfosAppli
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Une image de la vidéo en direct (JPEG) et le nombre de personnes vues par Flux. */
class ImageFlux(val jpeg: ByteArray, val personnes: Int)

/**
 * API du PC Flux (/api/v1), commune à Android et iOS. Le chemin réseau (direct, relais, clé épinglée) est fourni
 * par le [Transport] de la plateforme.
 */
class Api(val serveur: Serveur, private val jeton: String? = null) {
    private val transport: Transport = Plateforme.reseau.transport(serveur)

    companion object {
        /**
         * Essaie chaque adresse du QR code et renvoie la première qui répond avec la bonne clé. Hors du réseau du
         * PC Flux, chaque essai passe tout seul par le relais Internet. Sans adresse : directement par Internet.
         */
        suspend fun appairer(hotes: List<String>, port: Int, cle: String): Pair<Serveur, InfoServeur> {
            var derniere: Throwable = ErreurReseau("Aucune adresse")
            val liste = hotes.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("") }
            for (h in liste) {
                try {
                    val s = Serveur(h, port, cle)
                    val info = Api(s).info()
                    return s.copy(nom = info.nom) to info
                } catch (e: Exception) {
                    if (e.estCleIncorrecte()) throw e
                    derniere = e
                }
            }
            throw derniere
        }
    }

    // --- requêtes -------------------------------------------------------------------------
    private fun entetes(): Map<String, String> = buildMap {
        put("User-Agent", "FluxLite/${InfosAppli.version} (${InfosAppli.systeme})")
        if (jeton != null) put("Authorization", "Bearer $jeton")
    }

    private fun verifier(r: ReponseHttp): ReponseHttp {
        if (!r.reussie) {
            val rep = runCatching { JsonFlux.decodeFromString<Reponse>(r.texte) }.getOrNull()
            throw ErreurApi(r.code, rep?.erreur ?: "Erreur ${r.code}", rep?.statut)
        }
        return r
    }

    private suspend inline fun <reified T> get(chemin: String, delai: Int = 20): T =
        JsonFlux.decodeFromString<T>(verifier(transport.appel("GET", chemin, entetes(), null, delai)).texte)

    private suspend inline fun <reified T> envoyer(methode: String, chemin: String, corps: JsonObject): T {
        val r = transport.appel(methode, chemin, entetes() + ("Content-Type" to "application/json; charset=utf-8"),
            corps.toString())
        return JsonFlux.decodeFromString<T>(verifier(r).texte)
    }

    private suspend fun octets(chemin: String): ByteArray? {
        val r = transport.appel("GET", chemin, entetes(), null)
        if (r.code == 503 || r.code == 404) return null
        return verifier(r).corps
    }

    // --- serveur et compte --------------------------------------------------------------------
    suspend fun info(): InfoServeur = get("/info")

    suspend fun inscription(mail: String, motDePasse: String, nom: String, prenom: String, societe: String,
                            cguVersion: String): Reponse =
        envoyer("POST", "/inscription", buildJsonObject {
            put("mail", mail); put("mot_de_passe", motDePasse); put("nom", nom); put("prenom", prenom)
            put("societe", societe); put("cgu_version", cguVersion); put("appareil", InfosAppli.appareil)
            put("version_app", InfosAppli.version)
        })

    suspend fun connexion(mail: String, motDePasse: String): ReponseConnexion =
        envoyer("POST", "/connexion", buildJsonObject {
            put("mail", mail); put("mot_de_passe", motDePasse); put("appareil", InfosAppli.appareil)
            put("version_app", InfosAppli.version)
        })

    suspend fun deconnexion(): Reponse = envoyer("POST", "/deconnexion", JsonObject(emptyMap()))

    suspend fun profil(): Profil = get("/compte")

    suspend fun modifierProfil(nom: String? = null, prenom: String? = null, cguVersion: String? = null): Profil =
        envoyer("PATCH", "/compte", buildJsonObject {
            nom?.let { put("nom", it) }; prenom?.let { put("prenom", it) }; cguVersion?.let { put("cgu_version", it) }
        })

    suspend fun changerMotDePasse(ancien: String, nouveau: String): Reponse =
        envoyer("POST", "/compte/mot_de_passe", buildJsonObject { put("ancien", ancien); put("nouveau", nouveau) })

    suspend fun revoquerSession(id: Int?): Profil =
        envoyer("POST", "/compte/sessions/revoquer", JsonObject(mapOf("id" to (id?.let { JsonPrimitive(it) }
            ?: JsonPrimitive("autres")))))

    suspend fun exporterDonnees(): String = verifier(transport.appel("GET", "/compte/export", entetes(), null)).texte

    suspend fun supprimerCompte(motDePasse: String): Reponse =
        envoyer("DELETE", "/compte", buildJsonObject { put("mot_de_passe", motDePasse) })

    // --- caméras --------------------------------------------------------------------------------
    suspend fun cameras(): ListeCameras = get("/cameras")

    // --- plugin « Clavier d'armement » de Flux (Flux 0.14+) --------------------------------------
    suspend fun armement(): EtatArmement = get("/plugins/$PLUGIN_ARMEMENT/etat")

    /** Attente longue (Flux 0.14.1+) : rend la main dès que l'état de l'alarme change sur le PC Flux. */
    suspend fun armementAttente(version: Long?, delai: Int = 40): SignalPlugin =
        get(if (version == null) "/plugins/$PLUGIN_ARMEMENT/attente"
            else "/plugins/$PLUGIN_ARMEMENT/attente?version=$version&delai=$delai", delai = 70)

    /** action : "armer" ou "desarmer". secteurs vide = tous ceux autorisés pour ce code. */
    suspend fun armer(action: String, code: String, secteurs: List<String>): EtatArmement =
        envoyer("POST", "/plugins/$PLUGIN_ARMEMENT/action", buildJsonObject {
            put("action", action); put("code", code)
            put("secteurs", JsonArray(secteurs.map { JsonPrimitive(it) }))
        })

    // --- pilotage à distance (Flux 0.9+) -----------------------------------------------------
    suspend fun pilotage(): EtatPilotage = get("/pilotage")

    /** cle : "detection.actif", "camera.detection" (avec cameraId), "notif.actif", "mail.actif", "whatsapp.actif"… */
    suspend fun piloter(cle: String, valeur: Boolean, cameraId: String? = null): EtatPilotage =
        envoyer("POST", "/pilotage", buildJsonObject {
            put("cle", cle); put("valeur", valeur); cameraId?.let { put("camera", it) }
        })

    /** Plage horaire de la détection (Flux 0.10.1+). */
    suspend fun piloterHoraire(h: PlageHoraire): EtatPilotage =
        envoyer("POST", "/pilotage", buildJsonObject {
            put("cle", "horaire")
            put("valeur", buildJsonObject {
                put("actif", h.actif)
                put("debut", h.debut)
                put("fin", h.fin)
                put("jours", JsonArray(h.jours.map { JsonPrimitive(it) }))
            })
        })

    /** Vignette JPEG d'une caméra, ou null si l'image n'est pas disponible. */
    suspend fun image(cameraId: String, largeur: Int = 640): ByteArray? =
        octets("/cameras/$cameraId/image?largeur=$largeur")

    /** Vidéo en direct (MJPEG) : une image après l'autre, jusqu'à ce que l'écran se ferme. */
    fun flux(cameraId: String, fps: Int = 12, largeur: Int = 1280): Flow<ImageFlux> = flow {
        val decoupe = DecoupeMjpeg()
        transport.flux("/cameras/$cameraId/flux?fps=$fps&largeur=$largeur", entetes()).collect { morceau ->
            for (image in decoupe.ajouter(morceau)) emit(image)
        }
    }.buffer(Channel.CONFLATED)

    // --- journal et alertes ---------------------------------------------------------------------
    suspend fun journal(avant: Long? = null, cameraId: String? = null, limite: Int = 40): Journal {
        val q = buildList {
            add("limite=$limite"); avant?.let { add("avant=$it") }; cameraId?.let { add("camera=$it") }
        }.joinToString("&")
        return get("/journal?$q")
    }

    /** Photo d'une alerte (JPEG), ou null si elle n'existe plus. */
    suspend fun photo(id: Long): ByteArray? = octets("/journal/$id/photo")

    /** Attente longue : rend la main dès qu'une alerte arrive (ou après ~40 s). Sans `depuis` : point de départ. */
    suspend fun attente(depuis: Long?, delai: Int = 40): Attente =
        get(if (depuis == null) "/alertes/attente" else "/alertes/attente?depuis=$depuis&delai=$delai", delai = 70)
}
