package com.daoakashi.fluxlite.net

import com.daoakashi.fluxlite.InfosAppli
import com.daoakashi.fluxlite.alarme.LecteurSons
import com.daoakashi.fluxlite.data.Cloche

/**
 * Ce que chaque système (Android, iOS) fournit au code partagé. Installé au démarrage de l'application, avant
 * tout écran : `Plateforme.installer(…)`.
 */
object Plateforme {
    lateinit var reseau: Reseau
        private set
    lateinit var services: Services
        private set

    fun installer(reseau: Reseau, services: Services, infos: InfosAppli.Valeurs) {
        this.reseau = reseau
        this.services = services
        InfosAppli.definir(infos)
    }
}

/** Services du système utilisés par les écrans et la logique commune. */
interface Services {
    /** Ouvre une page web dans le navigateur. */
    fun ouvrirLien(url: String)

    /** Prépare un mail (application de messagerie du téléphone). */
    fun envoyerMail(adresse: String, sujet: String, corps: String)

    /** Partage un texte (export des données du compte…). */
    fun partager(titre: String, texte: String)

    /** Lit un QR code avec l'appareil photo : fini(texte lu, ou null si annulé) ; echec si pas de lecteur. */
    fun scannerQr(fini: (String?) -> Unit, echec: () -> Unit)

    /** Télécharge un petit fichier public (relais.json, version.json) ; null si injoignable. */
    suspend fun lireUrl(url: String): String?

    /**
     * Veille des alertes : arrierePlan = continuer appli fermée (service Android ; sur iOS, l'appli ne peut pas
     * rester connectée en arrière-plan). Appelée quand l'appli est au premier plan et connectée.
     */
    fun demarrerVeille(arrierePlan: Boolean)

    /** Vrai si l'appli peut rester connectée appli fermée (service Android). Faux sur iOS. */
    val arrierePlanPossible: Boolean

    /** Arrête la veille en arrière-plan (déconnexion, réglage coupé). */
    fun arreterVeille()

    /** Numéro de la nouvelle version de FluxLite disponible (bandeau), ou null. */
    val nouvelleVersion: kotlinx.coroutines.flow.StateFlow<String?>

    /** Vérifie s'il existe une nouvelle version de FluxLite (Android : site officiel ; iOS : TestFlight/App Store). */
    suspend fun verifierMaj(silencieux: Boolean) {}

    /** Lecteur des sons de l'alarme (bips des délais, sirène). */
    val sons: LecteurSons

    /** Notification d'alarme (entrée détectée, sirène) ; titre null = la retirer. */
    fun notifierAlarme(titre: String?, texte: String)

    /** Notification d'une alerte de caméra (photo JPEG facultative), selon la cloche. */
    fun notifierAlerte(e: Evenement, photo: ByteArray?, cloche: Cloche, regroupees: Int)

    /** Notification simple (session expirée…). */
    fun notifierMessage(titre: String, texte: String, id: Int)
}
