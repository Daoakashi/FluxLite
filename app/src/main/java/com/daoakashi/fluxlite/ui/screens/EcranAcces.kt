package com.daoakashi.fluxlite.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.daoakashi.fluxlite.net.Droits
import com.daoakashi.fluxlite.net.InvitationEnvoyee
import com.daoakashi.fluxlite.net.LIBELLES_DROITS
import com.daoakashi.fluxlite.net.LIBELLES_ROLES
import com.daoakashi.fluxlite.net.MachineFlux
import com.daoakashi.fluxlite.net.MembreFlux
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.icons.Icone
import com.daoakashi.fluxlite.ui.theme.Flux

/** Formulaire d'invitation ou de modification des droits. mail == null : nouvelle invitation. */
private data class Edition(val mail: String?, val role: String, val droits: Droits, val membreId: Int = 0)

/**
 * Accès à un enregistreur (détenteur et administrateurs) : personnes, invitations, droits caméra par caméra.
 * Le PC Flux applique les changements à sa prochaine synchronisation (30 s), même sur les vidéos déjà ouvertes.
 */
@Composable
fun EcranAcces(vm: AppViewModel, machine: MachineFlux, fermer: () -> Unit) {
    val c = Flux.c
    val acces by vm.acces.collectAsState()
    val moi by vm.moi.collectAsState()
    var edition by remember { mutableStateOf<Edition?>(null) }
    var retrait by remember { mutableStateOf<MembreFlux?>(null) }
    var transfert by remember { mutableStateOf<MembreFlux?>(null) }
    LaunchedEffect(machine.id) { vm.chargerAcces(machine.id) }
    val a = acces
    val jeSuisDetenteur = a?.moi?.role == "detenteur"
    val double = moi?.compte?.deuxFacteurs == true

    Box(Modifier.fillMaxSize().background(c.fond).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BoutonIcone(fermer, description = "Retour") { Icone(Ico.RETOUR, couleur = c.texte) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Accès", style = MaterialTheme.typography.headlineSmall, color = c.texte)
                    Text(machine.nom, style = MaterialTheme.typography.bodySmall, color = c.texte2)
                }
                BoutonIcone({ vm.chargerAcces(machine.id) }, description = "Actualiser") { Icone(Ico.RECHARGER, couleur = c.texte2) }
            }
            if (!double) {
                Spacer(Modifier.height(10.dp))
                Text("Conseil : activez la double authentification (Compte › Sécurité du compte). Votre compte ouvre des " +
                    "caméras : avec elle, un mot de passe volé ne suffit pas.", style = MaterialTheme.typography.bodyMedium, color = c.attention,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.attention.copy(alpha = 0.1f)).padding(12.dp))
            }
            Spacer(Modifier.height(12.dp))
            Bouton("Inviter une personne", { edition = Edition(null, "membre", Droits(direct = true, alertes = true, cameras = null)) },
                Modifier.fillMaxWidth(), icone = Ico.PERSONNE)
            Section("Personnes (${a?.membres?.size ?: 0})")
            Carte {
                for ((n, m) in a?.membres.orEmpty().withIndex()) {
                    if (n > 0) HorizontalDivider(color = c.trait.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
                    val modifiable = m.role != "detenteur" && m.id != a?.moi?.id && (jeSuisDetenteur || m.role == "membre")
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = modifiable) { edition = Edition(m.email, m.role, m.droits, m.id) }
                        .padding(vertical = 8.dp, horizontal = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.nomComplet + if (m.id == a?.moi?.id) " · vous" else "", style = MaterialTheme.typography.titleSmall,
                                color = c.texte, modifier = Modifier.weight(1f))
                            Puce(LIBELLES_ROLES[m.role] ?: m.role, if (m.role == "membre") c.texte2 else c.accentVif, fond = c.surface2, point = false)
                        }
                        Text(m.email + if (m.deuxFacteurs) " · double authentification" else "", style = MaterialTheme.typography.bodySmall, color = c.texte2)
                        Text(resumeDroits(m.role, m.droits), style = MaterialTheme.typography.bodySmall, color = c.texte3)
                        if (modifiable) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Bouton("Droits", { edition = Edition(m.email, m.role, m.droits, m.id) }, Modifier.weight(1f), StyleBouton.DISCRET)
                            Bouton("Retirer", { retrait = m }, Modifier.weight(1f), StyleBouton.DANGER)
                            if (jeSuisDetenteur) Bouton("Propriété", { transfert = m }, Modifier.weight(1f), StyleBouton.FANTOME)
                        }
                    }
                }
            }
            val invitations = a?.invitations.orEmpty()
            if (invitations.isNotEmpty()) {
                Section("Invitations en attente")
                Carte { for (i in invitations) LigneInvitationEnvoyee(i) { vm.annulerInvitation(machine.id, i.id) } }
            }
            Spacer(Modifier.height(14.dp))
            Text("Chaque accès (vidéo, journal, réglage) est noté dans le journal des accès du PC Flux. Les accès des " +
                "employés servent à la sécurité, pas au contrôle de leur travail : informez-les (CCT n° 68).",
                style = MaterialTheme.typography.bodySmall, color = c.texte3)
        }
    }

    edition?.let { e ->
        DialogueDroits(e, a?.cameras.orEmpty(), jeSuisDetenteur, { edition = null }) { mail, role, droits ->
            if (e.mail == null) vm.inviter(machine.id, mail, role, droits) else vm.modifierMembre(machine.id, e.membreId, role, droits)
            edition = null
        }
    }
    retrait?.let { m ->
        AlertDialog(onDismissRequest = { retrait = null }, containerColor = c.panneau,
            title = { Text("Retirer ${m.nomComplet} ?", color = c.texte) },
            text = { Text("Son accès à « ${machine.nom} » est coupé dans les 30 secondes, vidéos ouvertes comprises.", color = c.texte2) },
            confirmButton = { TextButton({ vm.retirerMembre(machine.id, m.id); retrait = null }) { Text("Retirer", color = c.danger) } },
            dismissButton = { TextButton({ retrait = null }) { Text("Annuler", color = c.texte2) } })
    }
    transfert?.let { m ->
        var mdp by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { transfert = null }, containerColor = c.panneau,
            title = { Text("Transférer la propriété ?", color = c.texte) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${m.nomComplet} deviendra le détenteur de « ${machine.nom} ». Vous resterez administrateur.", color = c.texte2)
                    Champ(mdp, { mdp = it }, "Votre mot de passe", motDePasse = true)
                }
            },
            confirmButton = { TextButton({ vm.transfererPropriete(machine.id, m.id, mdp); transfert = null }, enabled = mdp.isNotEmpty()) { Text("Transférer") } },
            dismissButton = { TextButton({ transfert = null }) { Text("Annuler", color = c.texte2) } })
    }
}

@Composable
private fun LigneInvitationEnvoyee(i: InvitationEnvoyee, annuler: () -> Unit) {
    val c = Flux.c
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(i.email, style = MaterialTheme.typography.titleSmall, color = c.texte)
            Text("${LIBELLES_ROLES[i.role] ?: i.role} · ${resumeDroits(i.role, i.droits)}", style = MaterialTheme.typography.bodySmall, color = c.texte3)
        }
        TextButton(annuler) { Text("Annuler", color = c.danger) }
    }
}

@Composable
private fun DialogueDroits(e: Edition, cameras: List<String>, detenteur: Boolean, fermer: () -> Unit,
                           valider: (String, String, Droits) -> Unit) {
    val c = Flux.c
    var mail by remember { mutableStateOf(e.mail.orEmpty()) }
    var role by remember { mutableStateOf(e.role) }
    var d by remember { mutableStateOf(e.droits) }
    fun cocher(cle: String, v: Boolean) {
        d = when (cle) {
            "direct" -> d.copy(direct = v); "journal" -> d.copy(journal = v); "alertes" -> d.copy(alertes = v)
            "pilotage" -> d.copy(pilotage = v); "commandes" -> d.copy(commandes = v); "armement" -> d.copy(armement = v)
            else -> d.copy(reglages = v)
        }
    }
    fun valeur(cle: String) = when (cle) {
        "direct" -> d.direct; "journal" -> d.journal; "alertes" -> d.alertes; "pilotage" -> d.pilotage
        "commandes" -> d.commandes; "armement" -> d.armement; else -> d.reglages
    }
    val admin = role == "admin"
    AlertDialog(
        onDismissRequest = fermer, containerColor = c.panneau,
        title = { Text(if (e.mail == null) "Inviter une personne" else "Droits de ${e.mail}", color = c.texte) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (e.mail == null) Champ(mail, { mail = it.trim() }, "Adresse mail", clavier = KeyboardType.Email)
                Spacer(Modifier.height(8.dp))
                Pilules(listOfNotNull("membre" to "Membre", ("admin" to "Administrateur").takeIf { detenteur }), role, { role = it })
                Spacer(Modifier.height(8.dp))
                if (admin) {
                    Text("Un administrateur voit tout et gère les membres (pas les autres administrateurs).",
                        style = MaterialTheme.typography.bodySmall, color = c.texte2)
                    if (detenteur) {
                        Spacer(Modifier.height(6.dp))
                        Case("Peut exporter photos et vidéos (police, preuve, droit d'accès)", d.exporter) { d = d.copy(exporter = it) }
                        Text("Chaque export est inscrit au registre du PC, avec un motif. Double authentification obligatoire. " +
                            "Un membre ne peut jamais exporter.", style = MaterialTheme.typography.bodySmall, color = c.texte3)
                    }
                } else {
                    for ((cle, libelle) in LIBELLES_DROITS) Case(libelle, valeur(cle)) { cocher(cle, it) }
                    Spacer(Modifier.height(6.dp))
                    Text("Caméras", style = MaterialTheme.typography.titleSmall, color = c.texte)
                    Case("Toutes, y compris celles ajoutées plus tard", d.toutesCameras) { d = d.copy(cameras = if (it) null else emptyList()) }
                    if (!d.toutesCameras) for (cam in cameras) Case(cam, cam in d.cameras.orEmpty()) { v ->
                        d = d.copy(cameras = if (v) d.cameras.orEmpty() + cam else d.cameras.orEmpty() - cam)
                    }
                }
            }
        },
        confirmButton = {
            val ok = (e.mail != null || Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$").matches(mail)) &&
                (admin || listOf(d.direct, d.journal, d.alertes, d.pilotage, d.commandes, d.armement, d.reglages).any { it })
            TextButton({ valider(mail, role, d) }, enabled = ok) { Text(if (e.mail == null) "Inviter" else "Enregistrer") }
        },
        dismissButton = { TextButton(fermer) { Text("Annuler", color = c.texte2) } },
    )
}

@Composable
private fun Case(texte: String, coche: Boolean, changer: (Boolean) -> Unit) {
    val c = Flux.c
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { changer(!coche) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(coche, changer, colors = CheckboxDefaults.colors(checkedColor = c.accent, uncheckedColor = c.texte2))
        Text(texte, style = MaterialTheme.typography.bodyMedium, color = c.texte)
    }
}
