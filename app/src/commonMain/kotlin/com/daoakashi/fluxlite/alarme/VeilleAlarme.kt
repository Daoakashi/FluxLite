package com.daoakashi.fluxlite.alarme

import com.daoakashi.fluxlite.Appli
import com.daoakashi.fluxlite.maintenantMs
import com.daoakashi.fluxlite.net.ErreurApi
import com.daoakashi.fluxlite.net.EtatArmement
import com.daoakashi.fluxlite.net.Plateforme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Suit l'alarme du PC Flux courant (plugin « Clavier d'armement ») pour les sons et la notification d'alarme,
 * même quand l'appli est fermée (lancée par le service de veille, ou par l'écoute locale).
 * Flux 0.14.1+ : attente longue, le PC réveille le téléphone dès que l'état change (une requête par ~40 s au repos).
 * Flux 0.14.0 : lecture de l'état toutes les 4 s si un secteur est actif, toutes les 20 s sinon.
 */
class VeilleAlarme(private val app: Appli = Appli.instance) {

    suspend fun boucle() {
        var version: Long? = null
        var attenteOk = true
        var pause = 2_000L
        var precedent: EtatArmement? = null
        while (true) {
            val api = app.api()
            if (api == null || app.reglages.maintenant().jeton == null) {
                delay(30_000); continue
            }
            try {
                val actif = precedent?.secteurs?.any { it.etat in listOf("sortie", "entree", "alarme") } == true
                if (attenteOk) {
                    try {
                        // Toujours relire au moins toutes les 10 s pendant un délai ou une alarme (pertes réseau)
                        version = api.armementAttente(version, if (actif) 10 else 40).version
                    } catch (e: ErreurApi) {
                        if (e.code != 404) throw e
                        // Flux 0.14.0 (pas d'attente) ou plugin absent : on le saura à la lecture de l'état
                        attenteOk = false
                    }
                } else {
                    delay(if (actif) 4_000 else 20_000)
                }
                val etat = api.armement()
                val recu = maintenantMs()
                SonsAlarme.mettreAJour(etat, recu)
                notifierAlarme(precedent, etat)
                precedent = etat
                pause = 2_000L
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErreurApi) {
                if (e.code == 401) return                   // session perdue : la veille principale s'en occupe
                if (e.code == 404 || e.code == 403) {       // plugin absent / désactivé, ou pas de droit de pilotage
                    precedent = null; version = null; attenteOk = true
                    delay(300_000); continue
                }
                delay(pause); pause = (pause * 2).coerceAtMost(60_000L)
            } catch (_: Exception) {
                delay(pause); pause = (pause * 2).coerceAtMost(60_000L)
            }
        }
    }
}

/** Notification d'alarme : à l'entrée dans un délai d'entrée ou une alarme ; retirée quand tout est calme. */
fun notifierAlarme(avant: EtatArmement?, apres: EtatArmement) {
    val graves = apres.secteurs.filter { it.etat == "entree" || it.etat == "alarme" }
    if (graves.isEmpty()) {
        if (avant?.secteurs?.any { it.etat == "entree" || it.etat == "alarme" } != false) Plateforme.services.notifierAlarme(null, "")
        return
    }
    val nouveaux = graves.filter { g -> avant?.secteurs?.none { it.id == g.id && it.etat == g.etat } ?: true }
    if (nouveaux.isEmpty()) return
    val alarme = graves.filter { it.etat == "alarme" }
    val titre = if (alarme.isNotEmpty()) "ALARME · " + alarme.joinToString(", ") { it.nom }
                else "Entrée détectée · " + graves.joinToString(", ") { it.nom }
    val texte = if (alarme.isNotEmpty()) alarme.first().origine.ifBlank { "Intrusion dans un secteur armé" }
                else "Secteur armé : code attendu dans ${graves.first().reste} s (${graves.first().origine})"
    Plateforme.services.notifierAlarme(titre, texte)
}
