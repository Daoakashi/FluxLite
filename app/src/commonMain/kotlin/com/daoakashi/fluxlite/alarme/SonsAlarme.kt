package com.daoakashi.fluxlite.alarme

import com.daoakashi.fluxlite.maintenantMs
import kotlin.concurrent.Volatile
import com.daoakashi.fluxlite.net.EtatArmement
import com.daoakashi.fluxlite.net.Plateforme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Sons de l'alarme sur le téléphone, calqués sur le clavier d'armement de Flux :
 *  - délai de sortie : un bip par seconde, deux par seconde pendant les 10 dernières ;
 *  - délai d'entrée (quelqu'un est entré, secteur armé) : double bip aigu, plus rapide les 5 dernières secondes ;
 *  - alarme : sirène en boucle tant que la sirène du PC Flux sonne.
 * Le son suit le volume des réveils (Android) ou de la sonnerie (iOS) ; le lecteur vient de la plateforme.
 * Les états viennent du PC Flux (écran Alarme ouvert, ou veille en arrière-plan) ; le téléphone ne décide rien.
 */
object SonsAlarme {
    enum class Mode { AUCUN, SORTIE, ENTREE, SIRENE }

    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lecteur: LecteurSons? = null
    private var sireneEnCours = false
    private var horloge: Job? = null

    @Volatile private var etat: EtatArmement? = null
    @Volatile private var recuA = 0L
    @Volatile private var signatureCoupee: String? = null
    private var dernierBip = 0L
    private var apercu: Mode? = null
    private var finApercu = 0L

    private val _mode = MutableStateFlow(Mode.AUCUN)
    /** Ce que le téléphone joue en ce moment (pour le bouton « Couper le son »). */
    val mode = _mode.asStateFlow()
    private val _actifs = MutableStateFlow(true)
    /** Réglage « Sons de l'alarme sur ce téléphone ». */
    val actifs = _actifs.asStateFlow()

    fun initialiser() {
        if (lecteur != null) return
        val l = Plateforme.services.sons
        l.charger()
        _actifs.value = l.actifs
        lecteur = l
        horloge = portee.launch {
            while (true) {
                tic()
                delay(100)
            }
        }
    }

    fun activer(oui: Boolean) {
        initialiser()
        lecteur?.actifs = oui
        _actifs.value = oui
    }

    /** Nouvel état lu sur le PC Flux (reçu à l'instant « recu », en ms). */
    fun mettreAJour(e: EtatArmement, recu: Long = maintenantMs()) {
        initialiser()
        etat = e
        recuA = recu
        if (signatureCoupee != null && signatureCoupee != signature(e)) signatureCoupee = null  // nouvelle situation
    }

    /** « Couper le son » : silence sur ce téléphone jusqu'au prochain changement (le PC Flux, lui, continue). */
    fun couper() {
        etat?.let { signatureCoupee = signature(it) }
        apercu = null
    }

    /** Écoute d'un son depuis l'écran Alarme (3 s). */
    fun essayer(m: Mode) {
        initialiser()
        apercu = m
        finApercu = maintenantMs() + 3000
        dernierBip = 0
    }

    private fun signature(e: EtatArmement) =
        e.secteurs.filter { it.etat in listOf("sortie", "entree", "alarme") }.joinToString { it.id + ":" + it.etat }

    /** Ce qu'il faut jouer maintenant, et les secondes restantes du délai le plus court. */
    fun calculer(e: EtatArmement?, recu: Long, maintenant: Long = maintenantMs()): Pair<Mode, Double> {
        if (e == null) return Mode.AUCUN to 0.0
        val ecoule = (maintenant - recu) / 1000.0
        if (e.secteurs.any { it.etat == "alarme" && it.sirene - ecoule > 0 }) return Mode.SIRENE to 0.0
        val entree = e.secteurs.filter { it.etat == "entree" }.map { it.reste - ecoule }.filter { it > 0 }
        if (entree.isNotEmpty()) return Mode.ENTREE to entree.min()
        val sortie = e.secteurs.filter { it.etat == "sortie" }.map { it.reste - ecoule }.filter { it > 0 }
        if (sortie.isNotEmpty()) return Mode.SORTIE to sortie.min()
        return Mode.AUCUN to 0.0
    }

    private fun tic() {
        val p = lecteur ?: return
        val maintenant = maintenantMs()
        val essai = apercu?.takeIf { maintenant < finApercu }
        if (essai == null) apercu = null
        val (calcule, reste) = calculer(etat, recuA, maintenant)
        val coupe = etat != null && signatureCoupee == signature(etat!!)
        val m = essai ?: if (!_actifs.value || coupe) Mode.AUCUN else calcule
        _mode.value = if (essai != null) Mode.AUCUN else m

        if (m == Mode.SIRENE) {
            if (!sireneEnCours) p.sirene(true)
            sireneEnCours = true
            return
        }
        if (sireneEnCours) {
            p.sirene(false)
            sireneEnCours = false
        }
        val periode = when (m) {
            Mode.SORTIE -> if (essai == null && reste <= 10) 500L else 1000L
            Mode.ENTREE -> if (essai == null && reste <= 5) 500L else 1000L
            else -> return
        }
        if (maintenant - dernierBip >= periode) {
            dernierBip = maintenant
            p.bip(entree = m == Mode.ENTREE)
        }
    }
}

/** Lecteur des sons de l'alarme, fourni par chaque plateforme (fichiers alarme_sortie, alarme_entree, alarme_sirene). */
interface LecteurSons {
    /** Prépare les sons (appelée une fois). */
    fun charger()

    /** Bip du délai de sortie (entree = false) ou double bip du délai d'entrée. */
    fun bip(entree: Boolean)

    /** Sirène en boucle : marche / arrêt. */
    fun sirene(marche: Boolean)

    /** Réglage « Sons de l'alarme sur ce téléphone », gardé par la plateforme. */
    var actifs: Boolean
}
