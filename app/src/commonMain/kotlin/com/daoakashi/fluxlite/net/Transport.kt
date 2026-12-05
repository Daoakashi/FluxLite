package com.daoakashi.fluxlite.net

import kotlinx.coroutines.flow.Flow

/** Adresse et clé d'un serveur Flux. hote vide : PC appairé hors de son réseau, joint seulement par Internet. */
data class Serveur(val hote: String, val port: Int, val cle: String, val nom: String = "Flux")

/** Réponse brute du PC Flux. */
class ReponseHttp(val code: Int, val corps: ByteArray) {
    val texte get() = corps.decodeToString()
    val reussie get() = code in 200..299
}

/**
 * Chemin HTTPS vers un PC Flux, fourni par chaque plateforme : réseau local d'abord, sinon Internet par le relais
 * Flux ; la clé du serveur est toujours vérifiée (épinglage). Les erreurs de réseau arrivent en [ErreurReseau].
 */
interface Transport {
    /** delaiLecture : secondes d'attente maximale de la réponse (attente longue : ~70 s). */
    suspend fun appel(methode: String, chemin: String, entetes: Map<String, String>, corps: String?,
                      delaiLecture: Int = 20): ReponseHttp

    /** Réponse lue au fil de l'eau (vidéo MJPEG). Code HTTP ≥ 400 : ErreurApi. */
    fun flux(chemin: String, entetes: Map<String, String>): Flow<ByteArray>
}

/** Réseau d'une plateforme : fabrique les transports et garde l'adresse du relais Internet. */
interface Reseau {
    fun transport(serveur: Serveur): Transport

    /** Relais du PC Flux (lien d'appairage ou /info) et relais publié sur le site ; texte vide = aucun. */
    fun definirRelais(propre: String? = null, site: String? = null)

    /** Relais utilisé (texte normalisé), ou null si aucun relais n'est connu. */
    fun relaisActif(): String?

    /** « direct », « internet » ou « » : chemin de la dernière connexion réussie à ce PC Flux. */
    fun route(cle: String): String

    /** Changement de réseau : réessayer tout de suite le chemin direct. */
    fun oublierEchecs()

    /** Prévenu à chaque connexion réussie (clé du serveur, route). */
    fun ecouterRoutes(rappel: (String, String) -> Unit)
}

/** Erreur de réseau, avec le message à montrer tel quel. */
class ErreurReseau(message: String, val cleIncorrecte: Boolean = false, val relais: Boolean = false) : Exception(message)

class ErreurApi(val code: Int, message: String, val statut: String? = null) : Exception(message)

/** Vrai si l'erreur vient d'une clé de serveur différente. */
fun Throwable.estCleIncorrecte(): Boolean = this is ErreurReseau && cleIncorrecte

const val MESSAGE_CLE_INCORRECTE = "Attention : ce serveur ne présente pas la bonne clé. Connexion refusée pour " +
        "votre sécurité. Vérifiez la clé dans Flux (page FluxLite)."

/** Message clair pour l'utilisateur, quelle que soit l'erreur. */
fun messageErreur(e: Throwable): String = when {
    e.estCleIncorrecte() -> MESSAGE_CLE_INCORRECTE
    e is ErreurApi -> e.message ?: "Erreur ${e.code}"
    e is ErreurReseau -> e.message ?: "Problème de réseau."
    else -> e.message ?: "Erreur inattendue"
}
