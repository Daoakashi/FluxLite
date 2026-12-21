package com.daoakashi.fluxlite.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daoakashi.fluxlite.net.CompteAdmin
import com.daoakashi.fluxlite.net.EntrepriseAdmin
import com.daoakashi.fluxlite.ui.AdminServeur
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.icons.Icone
import com.daoakashi.fluxlite.ui.theme.Flux
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun quand(t: Double?): String = if (t == null || t <= 0) "jamais" else
    SimpleDateFormat("d MMM yyyy à HH:mm", Locale.FRANCE).format(Date((t * 1000).toLong()))

/** Action choisie sur un compte, en attente de confirmation. */
private data class Choix(val srv: AdminServeur, val compte: CompteAdmin, val action: String)

/** Mot de passe provisoire créé par l'administrateur, montré une seule fois. */
private data class Provisoire(val compte: CompteAdmin, val mdp: String, val expire: Double?)

/**
 * Administration de tous les PC Flux où ce compte est « Administrateur » : demandes de connexion à accepter,
 * comptes à suspendre, droits, mots de passe provisoires, double authentification à retirer.
 * Chaque action est notée dans le journal du PC Flux concerné. Les autres administrateurs se gèrent dans Flux.
 */
@Composable
fun EcranAdmin(vm: AppViewModel, fermer: () -> Unit) {
    val c = Flux.c
    val liste by vm.admin.collectAsState()
    val charge by vm.adminCharge.collectAsState()
    val profil by vm.profil.collectAsState()
    var fiche by remember { mutableStateOf<Pair<AdminServeur, CompteAdmin>?>(null) }
    var accepter by remember { mutableStateOf<Pair<AdminServeur, CompteAdmin>?>(null) }
    var entreprise by remember { mutableStateOf<Pair<AdminServeur, CompteAdmin>?>(null) }
    var choix by remember { mutableStateOf<Choix?>(null) }
    var provisoire by remember { mutableStateOf<Provisoire?>(null) }
    LaunchedEffect(Unit) { vm.chargerAdmin() }

    Box(Modifier.fillMaxSize().background(c.fond).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BoutonIcone(fermer, description = "Retour") { Icone(Ico.RETOUR, couleur = c.texte) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Administration", style = MaterialTheme.typography.headlineSmall, color = c.texte)
                    Text("Vos PC Flux, depuis ce téléphone", style = MaterialTheme.typography.bodySmall, color = c.texte2)
                }
                BoutonIcone({ vm.chargerAdmin() }, description = "Actualiser") { Icone(Ico.RECHARGER, couleur = c.texte2) }
            }
            if (charge && liste.isEmpty()) {
                Spacer(Modifier.height(30.dp))
                MessageVide(Ico.BOUCLIER, "Aucun PC Flux à administrer", "Le propriétaire d'un PC Flux peut vous nommer " +
                    "administrateur dans Flux (page FluxLite › clic droit sur votre compte).")
            }
            for (srv in liste) {
                Section(srv.nom)
                val e = srv.etat
                if (e == null) {
                    Carte {
                        LigneReglage(Ico.ATTENTION, "Indisponible", srv.erreur ?: "PC Flux injoignable", couleur = c.attention)
                    }
                    continue
                }
                val attente = e.comptes.filter { it.statut == "attente" }
                if (attente.isNotEmpty()) {
                    Carte {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icone(Ico.CLOCHE_SIMPLE, taille = 18.dp, couleur = c.attention)
                            Spacer(Modifier.width(8.dp))
                            Text("Demandes de connexion (${attente.size})", style = MaterialTheme.typography.titleSmall, color = c.texte)
                        }
                        for (x in attente) {
                            HorizontalDivider(color = c.trait.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 8.dp))
                            Text(x.nomComplet, style = MaterialTheme.typography.titleSmall, color = c.texte)
                            Text(x.mail + (x.societe.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = c.texte2)
                            Text("Demandé le ${quand(x.creeLe)}" + (x.appareil?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = c.texte3)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Bouton("Accepter", { accepter = srv to x }, Modifier.weight(1f), icone = Ico.VERIF)
                                Bouton("Refuser", { choix = Choix(srv, x, "refuser") }, Modifier.weight(1f), StyleBouton.DANGER)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Carte {
                    val autres = e.comptes.filter { it.statut != "attente" }
                    Text("Comptes (${autres.size})", style = MaterialTheme.typography.titleSmall, color = c.texte,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                    for (x in autres) LigneCompte(x, moi = x.mail.equals(profil?.mail, true) && srv.cle == vm.etat.value?.serveur?.cle) {
                        fiche = srv to x
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Chaque action est notée dans le journal du PC Flux. Un autre administrateur ne peut être modifié que dans " +
                "Flux, sur le PC.", style = MaterialTheme.typography.bodySmall, color = c.texte3, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth())
        }
    }

    // --- fiche d'un compte : actions possibles ---
    fiche?.let { (srv, x) ->
        val autreAdmin = x.role == "admin" && !x.mail.equals(profil?.mail, true)
        val moi = x.mail.equals(profil?.mail, true)
        AlertDialog(
            onDismissRequest = { fiche = null }, containerColor = c.panneau,
            title = {
                Column {
                    Text(x.nomComplet, color = c.texte)
                    Text(x.mail, style = MaterialTheme.typography.bodySmall, color = c.texte2)
                }
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Entreprise : ${x.entreprise ?: "aucune"} · dernière connexion : ${quand(x.derniereConnexion)}" +
                        (x.appareil?.takeIf { it.isNotBlank() }?.let { "\n$it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = c.texte2)
                    Spacer(Modifier.height(8.dp))
                    if (autreAdmin) {
                        Text("C'est un autre administrateur : il se gère dans Flux, sur le PC.",
                            style = MaterialTheme.typography.bodyMedium, color = c.attention)
                    }
                    if (!moi) {
                        LigneReglage(Ico.SERVEUR, "Entreprise", x.entreprise ?: "Aucune (aucune caméra visible)",
                            onClick = { entreprise = srv to x; fiche = null })
                        LigneReglage(Ico.PILOTAGE, "Pilotage à distance", if (x.pilotage) "Autorisé" else "Non autorisé") {
                            Interrupteur(x.pilotage) { v ->
                                vm.actionAdmin(srv.cle, x.id, "modifier", buildJsonObject { put("pilotage", v) })
                                fiche = null
                            }
                        }
                    }
                    if (!autreAdmin && !moi) {
                        if (x.statut == "suspendu") LigneReglage(Ico.VERIF, "Réactiver le compte", null,
                            onClick = { choix = Choix(srv, x, "reactiver"); fiche = null })
                        else LigneReglage(Ico.CADENAS, "Suspendre le compte", "Il ne pourra plus se connecter",
                            onClick = { choix = Choix(srv, x, "suspendre"); fiche = null })
                        LigneReglage(Ico.CLE, "Nouveau mot de passe provisoire", "Ses appareils seront déconnectés",
                            onClick = { choix = Choix(srv, x, "reinitialiser"); fiche = null })
                    }
                    if (!moi) LigneReglage(Ico.TELEPHONE, "Déconnecter ses appareils", "${x.sessions} session(s) ouverte(s)",
                        onClick = { choix = Choix(srv, x, "deconnecter"); fiche = null })
                    if (!autreAdmin && !moi && x.deuxFacteurs) LigneReglage(Ico.BOUCLIER, "Retirer la double authentification",
                        "Téléphone perdu, appli effacée…", couleur = c.attention, onClick = { choix = Choix(srv, x, "reinitialiser_2fa"); fiche = null })
                    if (!autreAdmin && !moi) LigneReglage(Ico.POUBELLE, "Supprimer le compte", null, couleur = c.danger,
                        onClick = { choix = Choix(srv, x, "supprimer"); fiche = null })
                    if (moi) Text("C'est votre compte : gérez-le dans l'onglet Compte.",
                        style = MaterialTheme.typography.bodyMedium, color = c.texte2)
                }
            },
            confirmButton = { TextButton({ fiche = null }) { Text("Fermer") } },
        )
    }

    // --- accepter une demande : entreprise et pilotage ---
    accepter?.let { (srv, x) ->
        DialogueEntreprise("Accepter ${x.nomComplet}", srv.etat?.entreprises.orEmpty(), x.entrepriseId, true,
            { accepter = null }) { eid, pilotage ->
            vm.actionAdmin(srv.cle, x.id, "valider", buildJsonObject {
                if (eid != null) put("entreprise_id", eid) else put("entreprise_id", JsonNull)
            }) {
                if (pilotage) vm.actionAdmin(srv.cle, x.id, "modifier", buildJsonObject { put("pilotage", true) })
            }
            accepter = null
        }
    }
    entreprise?.let { (srv, x) ->
        DialogueEntreprise("Entreprise de ${x.nomComplet}", srv.etat?.entreprises.orEmpty(), x.entrepriseId, false,
            { entreprise = null }) { eid, _ ->
            vm.actionAdmin(srv.cle, x.id, "modifier", buildJsonObject {
                if (eid != null) put("entreprise_id", eid) else put("entreprise_id", JsonNull)
            })
            entreprise = null
        }
    }

    // --- confirmation des actions ---
    choix?.let { ch ->
        val nom = ch.compte.nomComplet
        val (titre, texte, bouton) = when (ch.action) {
            "refuser" -> Triple("Refuser la demande ?", "La demande de $nom sera supprimée.", "Refuser")
            "suspendre" -> Triple("Suspendre $nom ?", "Ses appareils sont déconnectés et il ne peut plus se connecter " +
                "jusqu'à réactivation.", "Suspendre")
            "reactiver" -> Triple("Réactiver $nom ?", "Il pourra de nouveau se connecter.", "Réactiver")
            "reinitialiser" -> Triple("Nouveau mot de passe provisoire ?", "Un mot de passe provisoire valable " +
                "${ch.srv.etat?.provisoireHeures ?: 72} h sera créé pour $nom. Ses appareils seront déconnectés. Sa " +
                "double authentification reste active.", "Créer")
            "deconnecter" -> Triple("Déconnecter ses appareils ?", "$nom devra se reconnecter sur tous ses appareils.", "Déconnecter")
            "reinitialiser_2fa" -> Triple("Retirer la double authentification ?", "À faire seulement si $nom a perdu son " +
                "téléphone ou ses codes, et après avoir vérifié son identité. Ses appareils seront déconnectés.", "Retirer")
            else -> Triple("Supprimer $nom ?", "Le compte et ses sessions seront effacés de ce PC Flux. Définitif.", "Supprimer")
        }
        AlertDialog(
            onDismissRequest = { choix = null }, containerColor = c.panneau,
            title = { Text(titre, color = c.texte) },
            text = { Text(texte, color = c.texte2) },
            confirmButton = {
                TextButton({
                    vm.actionAdmin(ch.srv.cle, ch.compte.id, ch.action) { r ->
                        r.motDePasseProvisoire?.let { provisoire = Provisoire(ch.compte, it, r.expireLe) }
                    }
                    choix = null
                }) { Text(bouton, color = if (ch.action in setOf("reactiver", "reinitialiser")) c.accentVif else c.danger) }
            },
            dismissButton = { TextButton({ choix = null }) { Text("Annuler", color = c.texte2) } },
        )
    }

    provisoire?.let { p -> DialogueProvisoire(p) { provisoire = null } }
}

@Composable
private fun LigneCompte(x: CompteAdmin, moi: Boolean, ouvrir: () -> Unit) {
    val c = Flux.c
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = ouvrir)
        .padding(vertical = 9.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(c.accentDoux), contentAlignment = Alignment.Center) {
            Text("${x.prenom.firstOrNull() ?: ' '}${x.nom.firstOrNull() ?: ' '}".trim().uppercase(),
                style = MaterialTheme.typography.labelLarge, color = c.accentVif)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(x.nomComplet + if (moi) " · vous" else "", style = MaterialTheme.typography.titleSmall, color = c.texte)
            Text(x.mail, style = MaterialTheme.typography.bodySmall, color = c.texte2)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                if (x.role == "admin") Puce("Admin", c.accentVif, fond = c.surface2, point = false)
                if (x.statut == "suspendu") Puce("Suspendu", c.danger, fond = c.surface2, point = false)
                if (x.deuxFacteurs) Puce("2FA", c.succes, fond = c.surface2, point = false)
                if (x.pilotage) Puce("Pilotage", c.texte2, fond = c.surface2, point = false)
                x.provisoireExpire?.let {
                    val expire = it * 1000 < System.currentTimeMillis()
                    Puce(if (expire) "Provisoire expiré" else "Provisoire jusqu'au ${quand(it)}",
                        if (expire) c.danger else c.attention, fond = c.surface2, point = false)
                }
            }
        }
        Icone(Ico.CHEVRON, taille = 18.dp, couleur = c.texte3)
    }
}

@Composable
private fun DialogueEntreprise(titre: String, entreprises: List<EntrepriseAdmin>, actuelle: Int?, avecPilotage: Boolean,
                               fermer: () -> Unit, valider: (Int?, Boolean) -> Unit) {
    val c = Flux.c
    var choisie by remember { mutableStateOf(actuelle) }
    var pilotage by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = fermer, containerColor = c.panneau,
        title = { Text(titre, color = c.texte) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("L'entreprise décide des caméras visibles.", style = MaterialTheme.typography.bodySmall, color = c.texte2)
                for (e in listOf<EntrepriseAdmin?>(null) + entreprises) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { choisie = e?.id },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(choisie == e?.id, { choisie = e?.id }, colors = RadioButtonDefaults.colors(selectedColor = c.accent))
                        Text(e?.nom ?: "Aucune (aucune caméra visible)", color = c.texte)
                    }
                }
                if (avecPilotage) Row(Modifier.fillMaxWidth().clickable { pilotage = !pilotage },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(pilotage, { pilotage = it }, colors = CheckboxDefaults.colors(checkedColor = c.accent))
                    Text("Autoriser le pilotage à distance", color = c.texte)
                }
            }
        },
        confirmButton = { TextButton({ valider(choisie, pilotage) }) { Text(if (avecPilotage) "Accepter" else "Enregistrer") } },
        dismissButton = { TextButton(fermer) { Text("Annuler", color = c.texte2) } },
    )
}

@Composable
private fun DialogueProvisoire(p: Provisoire, fermer: () -> Unit) {
    val c = Flux.c
    val contexte = LocalContext.current
    val expire = p.expire?.let { quand(it) }
    AlertDialog(
        onDismissRequest = {}, containerColor = c.panneau,
        title = { Text("Mot de passe provisoire", color = c.texte) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pour ${p.compte.nomComplet} (${p.compte.mail}). Transmettez-le par un moyen sûr : il ne sera plus affiché.",
                    color = c.texte2)
                Text(p.mdp, fontFamily = FontFamily.Monospace, fontSize = 24.sp, color = c.texte, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(14.dp))
                Text("Valable une seule fois" + (expire?.let { ", jusqu'au $it" } ?: "") + ". À sa connexion, FluxLite lui " +
                    "fera choisir son propre mot de passe. Majuscules, espaces et tirets n'ont pas d'importance.",
                    style = MaterialTheme.typography.bodySmall, color = c.texte3)
            }
        },
        confirmButton = {
            Row {
                TextButton({
                    contexte.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Mot de passe provisoire", p.mdp))
                }) { Text("Copier") }
                TextButton({
                    contexte.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Ton mot de passe provisoire FluxLite : ${p.mdp}" +
                            (expire?.let { " (valable jusqu'au $it)" } ?: "")), "Envoyer le mot de passe"))
                }) { Text("Envoyer") }
                TextButton(fermer) { Text("C'est noté") }
            }
        },
    )
}
