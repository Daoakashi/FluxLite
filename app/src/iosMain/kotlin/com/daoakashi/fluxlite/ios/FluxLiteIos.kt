package com.daoakashi.fluxlite.ios

import androidx.compose.ui.window.ComposeUIViewController
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.daoakashi.fluxlite.Appli
import com.daoakashi.fluxlite.InfosAppli
import com.daoakashi.fluxlite.alarme.LecteurSons
import com.daoakashi.fluxlite.data.Cloche
import com.daoakashi.fluxlite.data.ModeAlertes
import com.daoakashi.fluxlite.net.Evenement
import com.daoakashi.fluxlite.net.Plateforme
import com.daoakashi.fluxlite.net.Services
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.Etape
import com.daoakashi.fluxlite.ui.RacineFluxLite
import com.daoakashi.fluxlite.ui.lireLienAppairage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import okio.Path.Companion.toPath
import platform.UIKit.UIViewController
import kotlin.coroutines.resume

/**
 * Point d'entrée iOS, appelé par l'appli Swift (iosApp) :
 *   let controleur = FluxLiteIosKt.creerFluxLite(natif: NatifIos())
 * puis, aux bons moments : FluxLiteIos.shared.auPremierPlan(), .lienOuvert(url:), .cameraDemandee(id:).
 */
fun creerFluxLite(natif: Natif): UIViewController {
    FluxLiteIos.demarrer(natif)
    return ComposeUIViewController { RacineFluxLite(FluxLiteIos.vm) }
}

object FluxLiteIos {
    lateinit var natif: Natif
        private set
    lateinit var vm: AppViewModel
        private set
    private var demarre = false

    fun demarrer(n: Natif) {
        if (demarre) return
        demarre = true
        natif = n
        Plateforme.installer(ReseauIos(n), ServicesIos(n), InfosAppli.Valeurs(
            version = n.version, appareil = n.appareil, plateforme = "ios"))
        Appli(PreferenceDataStoreFactory.createWithPath(produceFile = { "${n.dossierDonnees}/fluxlite.preferences_pb".toPath() }))
        vm = AppViewModel()
    }

    /** L'appli revient au premier plan : reprendre l'écoute des alertes, réessayer le réseau local. */
    fun auPremierPlan() {
        if (!demarre) return
        Plateforme.reseau.oublierEchecs()
        if (vm.etape.value == Etape.PRINCIPAL) vm.demarrerVeille()
    }

    /** Lien fluxlite://appairer?… ouvert (QR code scanné avec l'appareil photo de l'iPhone). */
    fun lienOuvert(url: String) {
        if (!demarre) return
        lireLienAppairage(url)?.let { vm.appairageRecu.value = it }
    }

    /** Notification d'alerte touchée : ouvrir la caméra. */
    fun cameraDemandee(id: String) {
        if (!demarre) return
        vm.cameraDemandee.value = id
    }

    /** Bouton « Couper le son » de la notification d'alarme. */
    fun couperSon() = com.daoakashi.fluxlite.alarme.SonsAlarme.couper()
}

private class ServicesIos(private val n: Natif) : Services {
    override fun ouvrirLien(url: String) = n.ouvrirLien(url)
    override fun envoyerMail(adresse: String, sujet: String, corps: String) = n.envoyerMail(adresse, sujet, corps)
    override fun partager(titre: String, texte: String) = n.partager(titre, texte)
    override fun scannerQr(fini: (String?) -> Unit, echec: () -> Unit) = n.scannerQr(fini, echec)

    override suspend fun lireUrl(url: String): String? = suspendCancellableCoroutine { suite ->
        n.lireUrl(url) { texte -> if (suite.isActive) suite.resume(texte) }
    }

    /** iOS suspend les applis en arrière-plan : les alertes arrivent quand FluxLite est ouvert. */
    override val arrierePlanPossible = false
    override fun demarrerVeille(arrierePlan: Boolean) {}
    override fun arreterVeille() {}

    override val nouvelleVersion: StateFlow<String?> = MutableStateFlow(null)   // TestFlight / App Store s'en chargent

    override val sons: LecteurSons = object : LecteurSons {
        override fun charger() = n.chargerSons()
        override fun bip(entree: Boolean) = n.bip(entree)
        override fun sirene(marche: Boolean) = n.sirene(marche)
        override var actifs: Boolean
            get() = n.sonsActifs
            set(v) { n.sonsActifs = v }
    }

    override fun notifierAlarme(titre: String?, texte: String) {
        if (titre == null) n.retirerNotification("alarme")
        else n.notifier("alarme", titre, texte, null, sonore = false, critique = true)
    }

    override fun notifierAlerte(e: Evenement, photo: ByteArray?, cloche: Cloche, regroupees: Int) {
        val camera = if (e.serveur.isNotBlank()) "${e.camera} · ${e.serveur}" else e.camera
        val titre = if (e.prioritaire) "⚠ $camera · Liste noire" else camera
        val texte = e.texte + if (regroupees > 0) "  (+$regroupees pendant le délai)" else ""
        val sonore = e.prioritaire || cloche.mode != ModeAlertes.SILENCIEUSES
        n.notifier("camera|${e.cameraId}", titre, texte, photo?.versNSData(), sonore, critique = false)
    }

    override fun notifierMessage(titre: String, texte: String, id: Int) =
        n.notifier("message|$id", titre, texte, null, sonore = true, critique = false)
}
