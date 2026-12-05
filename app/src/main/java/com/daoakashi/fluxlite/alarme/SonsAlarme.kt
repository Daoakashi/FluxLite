package com.daoakashi.fluxlite.alarme

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.daoakashi.fluxlite.R
import com.daoakashi.fluxlite.net.EtatArmement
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
 * Flux de son « alarme » d'Android : le son suit le volume des réveils et passe même en mode silencieux.
 * Les états viennent du PC Flux (écran Alarme ouvert, ou veille en arrière-plan) ; le téléphone ne décide rien.
 */
object SonsAlarme {
    enum class Mode { AUCUN, SORTIE, ENTREE, SIRENE }

    private const val PREFS = "alarme"
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pool: SoundPool? = null
    private var idSortie = 0
    private var idEntree = 0
    private var idSirene = 0
    private var fluxSirene = 0
    private var horloge: Job? = null
    private var prefs: android.content.SharedPreferences? = null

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

    @Synchronized
    fun initialiser(context: Context) {
        if (pool != null) return
        val app = context.applicationContext
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { _actifs.value = it.getBoolean("sons", true) }
        val attr = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attr).build().also {
            idSortie = it.load(app, R.raw.alarme_sortie, 1)
            idEntree = it.load(app, R.raw.alarme_entree, 1)
            idSirene = it.load(app, R.raw.alarme_sirene, 1)
        }
        horloge = portee.launch {
            while (true) {
                tic()
                delay(100)
            }
        }
    }

    fun activer(context: Context, oui: Boolean) {
        initialiser(context)
        prefs?.edit()?.putBoolean("sons", oui)?.apply()
        _actifs.value = oui
    }

    /** Nouvel état lu sur le PC Flux (reçu à l'instant « recu », en ms). */
    fun mettreAJour(context: Context, e: EtatArmement, recu: Long = System.currentTimeMillis()) {
        initialiser(context)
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
    fun essayer(context: Context, m: Mode) {
        initialiser(context)
        apercu = m
        finApercu = System.currentTimeMillis() + 3000
        dernierBip = 0
    }

    private fun signature(e: EtatArmement) =
        e.secteurs.filter { it.etat in listOf("sortie", "entree", "alarme") }.joinToString { it.id + ":" + it.etat }

    /** Ce qu'il faut jouer maintenant, et les secondes restantes du délai le plus court. */
    fun calculer(e: EtatArmement?, recu: Long, maintenant: Long = System.currentTimeMillis()): Pair<Mode, Double> {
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
        val p = pool ?: return
        val maintenant = System.currentTimeMillis()
        val essai = apercu?.takeIf { maintenant < finApercu }
        if (essai == null) apercu = null
        val (calcule, reste) = calculer(etat, recuA, maintenant)
        val coupe = etat != null && signatureCoupee == signature(etat!!)
        val m = essai ?: if (!_actifs.value || coupe) Mode.AUCUN else calcule
        _mode.value = if (essai != null) Mode.AUCUN else m

        if (m == Mode.SIRENE) {
            if (fluxSirene == 0) fluxSirene = p.play(idSirene, 1f, 1f, 2, -1, 1f)
            return
        }
        if (fluxSirene != 0) {
            p.stop(fluxSirene)
            fluxSirene = 0
        }
        val periode = when (m) {
            Mode.SORTIE -> if (essai == null && reste <= 10) 500L else 1000L
            Mode.ENTREE -> if (essai == null && reste <= 5) 500L else 1000L
            else -> return
        }
        if (maintenant - dernierBip >= periode) {
            dernierBip = maintenant
            p.play(if (m == Mode.ENTREE) idEntree else idSortie, 1f, 1f, 1, 0, 1f)
        }
    }
}
