package com.daoakashi.fluxlite.ios

import platform.Foundation.NSData

/**
 * Briques système d'iOS, écrites en Swift dans l'appli iosApp (Network.framework, URLSession, AVFoundation,
 * trousseau, notifications) et passées au démarrage : `MainViewControllerKt.creerFluxLite(natif:)`.
 * Tout le reste (choix du chemin, vérification de la clé du PC Flux, écrans, logique) est en Kotlin commun.
 */
interface Natif {
    // --- appareil ---------------------------------------------------------------------------------------
    /** « 1.7.0 » (CFBundleShortVersionString). */
    val version: String
    /** « iPhone 15 · iOS 18.2 », « iPad · iPadOS 18.2 ». */
    val appareil: String

    // --- réseau -----------------------------------------------------------------------------------------
    /** Le PC Flux répond-il sur le réseau local ? (connexion TCP d'essai, délai court) */
    fun sonder(hote: String, port: Int, delaiMs: Int, fini: (Boolean) -> Unit)

    /**
     * Ouvre (ou réutilise) une boucle locale 127.0.0.1:port vers le relais du serveur Flux (Cloudflare) :
     * chaque connexion acceptée ouvre une WebSocket wss://relais/relais/CLÉ, s'y présente
     * (« FLUXRELAIS/1 CLIENT CLÉ ») puis recopie les octets dans les deux sens. fini(port, null) ou fini(0, erreur).
     */
    fun ouvrirPont(relais: String, cle: String, fini: (Int, String?) -> Unit)

    /**
     * Requête HTTPS vers le PC Flux. Le certificat présenté est passé à `verifier` (DER) : la connexion n'est
     * acceptée que s'il rend vrai (clé épinglée). fini(code HTTP, corps, erreur, clé refusée).
     */
    fun requete(url: String, methode: String, entetes: Map<String, String>, corps: NSData?, delaiSecondes: Double,
                verifier: (NSData) -> Boolean, fini: (Int, NSData?, String?, Boolean) -> Unit): Annulable

    /** Réponse lue au fil de l'eau (vidéo MJPEG) : donnees(morceau)…, puis fin(code HTTP, erreur, clé refusée). */
    fun flux(url: String, entetes: Map<String, String>, verifier: (NSData) -> Boolean,
             donnees: (NSData) -> Unit, fin: (Int, String?, Boolean) -> Unit): Annulable

    /** Petit fichier public (HTTPS ordinaire, certificat vérifié normalement) ; null si injoignable. */
    fun lireUrl(url: String, fini: (String?) -> Unit)

    // --- services ---------------------------------------------------------------------------------------
    fun ouvrirLien(url: String)
    fun envoyerMail(adresse: String, sujet: String, corps: String)
    fun partager(titre: String, texte: String)
    /** Lecteur de QR code (caméra) : fini(texte) ou fini(null) si annulé ; echec() si pas de caméra / refus. */
    fun scannerQr(fini: (String?) -> Unit, echec: () -> Unit)

    /** Chiffre / déchiffre avec une clé AES gardée dans le trousseau iOS (jamais exportée). */
    fun chiffrer(texte: String): String
    fun dechiffrer(donnees: String): String?

    /** Dossier des réglages de l'appli (Application Support). */
    val dossierDonnees: String

    // --- sons et notifications ----------------------------------------------------------------------------
    fun chargerSons()
    fun bip(entree: Boolean)
    fun sirene(marche: Boolean)
    var sonsActifs: Boolean

    fun demanderNotifications(fini: (Boolean) -> Unit)
    /** Notification locale : id identique = remplace la précédente ; titre vide = retirer. */
    fun notifier(id: String, titre: String, texte: String, image: NSData?, sonore: Boolean, critique: Boolean)
    fun retirerNotification(id: String)
}

/** Opération en cours qu'on peut interrompre (requête, vidéo). */
interface Annulable {
    fun annuler()
}
