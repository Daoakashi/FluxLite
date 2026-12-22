package com.daoakashi.fluxlite.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daoakashi.fluxlite.net.InvitationFlux
import com.daoakashi.fluxlite.net.LIBELLES_ROLES
import com.daoakashi.fluxlite.net.MachineFlux
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.icons.Icone
import com.daoakashi.fluxlite.ui.icons.LogoVagues
import com.daoakashi.fluxlite.ui.theme.Flux

/** Résumé lisible des droits d'un membre. */
fun resumeDroits(role: String, d: com.daoakashi.fluxlite.net.Droits): String {
    if (role == "detenteur" || role == "admin") return "Tous les droits"
    val l = listOfNotNull(
        "direct".takeIf { d.direct }, "journal".takeIf { d.journal }, "alertes".takeIf { d.alertes },
        "réglages détection".takeIf { d.pilotage }, "caméras marche/arrêt".takeIf { d.commandes },
        "alarme".takeIf { d.armement }, "voir réglages".takeIf { d.reglages },
    )
    val cams = if (d.toutesCameras) "toutes les caméras" else d.cameras.orEmpty().joinToString(", ").ifBlank { "aucune caméra" }
    return (l.joinToString(", ").ifBlank { "aucun droit" }) + " · " + cams
}

/** Accueil après la connexion au compte : enregistreurs du compte, invitations reçues, ajout par QR code. */
@Composable
fun EcranEnregistreurs(vm: AppViewModel) {
    val c = Flux.c
    val moi by vm.moi.collectAsState()
    val etat by vm.etat.collectAsState()
    val occupe by vm.occupe.collectAsState()
    var scanner by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.chargerMoi() }
    if (scanner) {
        Box(Modifier.fillMaxSize()) {
            EcranAppairage(vm)
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)) {
                BoutonIcone({ scanner = false }, description = "Retour") { Icone(Ico.RETOUR, couleur = c.texte) }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().background(c.fond).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoVagues(taille = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Mes enregistreurs", style = MaterialTheme.typography.headlineSmall, color = c.texte)
                    Text(moi?.compte?.let { "${it.nomComplet} · ${it.email}" } ?: etat?.compteMail.orEmpty(),
                        style = MaterialTheme.typography.bodySmall, color = c.texte2)
                }
                BoutonIcone({ vm.chargerMoi() }, description = "Actualiser") { Icone(Ico.RECHARGER, couleur = c.texte2) }
            }
            val invitations = moi?.invitations.orEmpty()
            if (invitations.isNotEmpty()) {
                Section("Invitations")
                Carte { for (i in invitations) LigneInvitation(i, { vm.repondreInvitation(i.id, true) }, { vm.repondreInvitation(i.id, false) }) }
            }
            Section("Enregistreurs de mon compte")
            val machines = moi?.machines.orEmpty()
            if (machines.isEmpty()) {
                MessageVide(Ico.SERVEUR, "Aucun enregistreur pour l'instant", "Propriétaire : scannez le QR code affiché " +
                    "dans Flux (page FluxLite), puis saisissez le code de prise de possession. Employé : demandez au " +
                    "propriétaire de vous inviter avec votre adresse mail.")
            } else Carte {
                for ((n, m) in machines.withIndex()) {
                    if (n > 0) HorizontalDivider(color = c.trait.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
                    LigneReglage(Ico.SERVEUR, m.nom.ifBlank { "Enregistreur" },
                        "${LIBELLES_ROLES[m.role] ?: m.role} · " + when (m.statut) {
                            "attente" -> "en attente d'activation"
                            "suspendue" -> "services à distance suspendus"
                            else -> if (m.enLigne) "en ligne" else "hors ligne"
                        }, onClick = { if (!occupe) vm.ouvrirMachine(m) })
                }
            }
            Spacer(Modifier.height(16.dp))
            Bouton("Ajouter un enregistreur (QR code)", { scanner = true }, Modifier.fillMaxWidth(), icone = Ico.QR)
            Spacer(Modifier.height(8.dp))
            if (etat?.ajoutDepuis != null) {
                Bouton("Annuler : revenir à mon enregistreur", { vm.annulerAjout() }, Modifier.fillMaxWidth(), StyleBouton.DISCRET, Ico.RETOUR)
                Spacer(Modifier.height(8.dp))
            }
            Bouton("Se déconnecter du compte", { vm.deconnexionCompte() }, Modifier.fillMaxWidth(), StyleBouton.FANTOME, Ico.SORTIE)
        }
    }
}

@Composable
private fun LigneInvitation(i: InvitationFlux, accepter: () -> Unit, refuser: () -> Unit) {
    val c = Flux.c
    Column(Modifier.padding(vertical = 6.dp, horizontal = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icone(Ico.MAIL, taille = 18.dp, couleur = c.accentVif)
            Spacer(Modifier.width(8.dp))
            Text(i.machine.ifBlank { "Enregistreur" }, style = MaterialTheme.typography.titleSmall, color = c.texte)
        }
        Text("${i.invitePar ?: "Le propriétaire"} vous invite comme ${LIBELLES_ROLES[i.role]?.lowercase() ?: i.role} : " +
            resumeDroits(i.role, i.droits), style = MaterialTheme.typography.bodySmall, color = c.texte2)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Bouton("Accepter", accepter, Modifier.weight(1f), icone = Ico.VERIF)
            Bouton("Refuser", refuser, Modifier.weight(1f), StyleBouton.FANTOME)
        }
    }
}

@Suppress("unused")
private fun MachineFlux.titre() = nom.ifBlank { cle.take(8) }
