package com.daoakashi.fluxlite.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daoakashi.fluxlite.net.TotpFlux
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.theme.Flux

/**
 * Compte › Sécurité du compte Flux : appli d'authentification (TOTP) et codes de secours, mot de passe.
 * Obligatoire pour le détenteur et les administrateurs d'un enregistreur (gestion des accès).
 */
@Composable
fun CarteSecuriteCompte(vm: AppViewModel) {
    val c = Flux.c
    val moi by vm.moi.collectAsState()
    val codes by vm.codesSecours.collectAsState()
    val totp by vm.totpEnCours.collectAsState()
    val erreur by vm.erreurDialogue.collectAsState()
    val occupe by vm.occupe.collectAsState()
    var retirer by remember { mutableStateOf(false) }
    var mdp by remember { mutableStateOf(false) }
    val actif = moi?.compte?.deuxFacteurs == true
    Section("Sécurité du compte Flux")
    Carte {
        LigneReglage(Ico.BOUCLIER, "Double authentification",
            if (actif) "Activée · appli d'authentification et codes de secours" else "Recommandée : protège votre compte si votre mot de passe est volé") {
            Interrupteur(actif) { v -> if (v) vm.preparerTotp() else retirer = true }
        }
        LigneReglage(Ico.CADENAS, "Changer de mot de passe", "Vos autres appareils seront déconnectés", onClick = { mdp = true })
    }
    totp?.let { p -> DialogueTotp(p, erreur, occupe, { vm.totpEnCours.value = null; vm.erreurDialogue.value = null }) { code, motDePasse -> vm.activerTotp(code, motDePasse) {} } }
    codes?.let { liste -> DialogueCodesSecours(liste) { vm.codesSecours.value = null } }
    if (retirer) DialogueCodeEtMdp("Retirer la double authentification", "Code de l'appli ou code de secours", erreur, occupe, { retirer = false; vm.erreurDialogue.value = null }) { code, m ->
        vm.desactiverTotp(code, m) { retirer = false }
    }
    if (mdp) DialogueChangerMdp(erreur, occupe, { mdp = false; vm.erreurDialogue.value = null }) { a, n -> vm.changerMotDePasseCompte(a, n) { mdp = false } }
}

@Composable
private fun DialogueCodeEtMdp(titre: String, libelleCode: String, erreur: String?, occupe: Boolean, fermer: () -> Unit, valider: (String, String) -> Unit) {
    val c = Flux.c
    var code by remember { mutableStateOf("") }
    var mdp by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = fermer, containerColor = c.panneau, title = { Text(titre, color = c.texte) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Champ(code, { code = it.take(12) }, libelleCode, clavier = KeyboardType.Ascii)
                Champ(mdp, { mdp = it }, "Votre mot de passe", motDePasse = true)
                MessageErreur(erreur)
            }
        },
        confirmButton = { TextButton({ valider(code, mdp) }, enabled = !occupe && code.length >= 6 && mdp.isNotEmpty()) { Text("Confirmer") } },
        dismissButton = { TextButton(fermer) { Text("Annuler", color = c.texte2) } })
}

@Composable
private fun DialogueChangerMdp(erreur: String?, occupe: Boolean, fermer: () -> Unit, valider: (String, String) -> Unit) {
    val c = Flux.c
    var a by remember { mutableStateOf("") }
    var n by remember { mutableStateOf("") }
    var n2 by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = fermer, containerColor = c.panneau, title = { Text("Changer de mot de passe", color = c.texte) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Champ(a, { a = it }, "Mot de passe actuel", motDePasse = true, remplissage = androidx.compose.ui.autofill.ContentType.Password)
                Champ(n, { n = it }, "Nouveau mot de passe", motDePasse = true, aide = forceMotDePasse(n).second,
                    remplissage = androidx.compose.ui.autofill.ContentType.NewPassword)
                Champ(n2, { n2 = it }, "Confirmer", motDePasse = true, erreur = n2.isNotEmpty() && n2 != n)
                MessageErreur(erreur)
            }
        },
        confirmButton = { TextButton({ valider(a, n) }, enabled = !occupe && a.isNotEmpty() && motDePasseAccepte(n) && n == n2) { Text("Changer") } },
        dismissButton = { TextButton(fermer) { Text("Annuler", color = c.texte2) } })
}

@Composable
private fun DialogueTotp(p: TotpFlux, erreur: String?, occupe: Boolean, fermer: () -> Unit, valider: (String, String) -> Unit) {
    val c = Flux.c
    val contexte = LocalContext.current
    var code by remember { mutableStateOf("") }
    var mdp by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = fermer, containerColor = c.panneau,
        title = { Text("Appli d'authentification", color = c.texte) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. Ajoutez FluxLite à votre appli d'authentification (Google Authenticator, Microsoft Authenticator, 2FAS…).",
                    color = c.texte2)
                Bouton("Ouvrir l'appli d'authentification", {
                    runCatching { contexte.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.lien))) }
                        .onFailure {
                            Toast("Aucune appli d'authentification trouvée : installez-en une, ou copiez la clé.", contexte)
                        }
                }, Modifier.fillMaxWidth(), icone = Ico.BOUCLIER)
                Text("Ou saisissez cette clé à la main :", style = MaterialTheme.typography.bodySmall, color = c.texte3)
                SelectionContainer {
                    Text(p.secretGroupe.ifBlank { p.secret }, fontFamily = FontFamily.Monospace, fontSize = 15.sp, color = c.texte,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(12.dp))
                }
                TextButton({
                    copierSensible(contexte, "Clé FluxLite", p.secret)
                }) { Text("Copier la clé") }
                Text("2. Saisissez le code à 6 chiffres qu'elle affiche, et votre mot de passe.", color = c.texte2)
                Champ(code, { code = it.filter { ch -> ch.isDigit() }.take(6) }, "Code à 6 chiffres", clavier = KeyboardType.NumberPassword)
                Champ(mdp, { mdp = it }, "Votre mot de passe", motDePasse = true,
                    remplissage = androidx.compose.ui.autofill.ContentType.Password)
                MessageErreur(erreur)
            }
        },
        confirmButton = {
            TextButton({ valider(code, mdp) }, enabled = !occupe && code.length == 6 && mdp.isNotEmpty()) {
                Text(if (occupe) "Activation…" else "Activer")
            }
        },
        dismissButton = { TextButton(fermer) { Text("Annuler", color = c.texte2) } },
    )
}

@Composable
private fun DialogueCodesSecours(codes: List<String>, fermer: () -> Unit) {
    val c = Flux.c
    val contexte = LocalContext.current
    val texte = codes.joinToString("\n")
    AlertDialog(
        onDismissRequest = {}, containerColor = c.panneau,
        title = { Text("Vos codes de secours", color = c.texte) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Gardez-les en lieu sûr (papier, gestionnaire de mots de passe). Chacun permet une connexion si vous perdez " +
                    "votre téléphone. Ils ne seront plus affichés.", color = c.texte2)
                SelectionContainer {
                    Text(codes.chunked(2).joinToString("\n") { it.joinToString("    ") }, fontFamily = FontFamily.Monospace,
                        fontSize = 17.sp, color = c.texte, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(14.dp))
                }
            }
        },
        confirmButton = {
            Row {
                TextButton({
                    copierSensible(contexte, "Codes de secours", texte)
                }) { Text("Copier") }
                TextButton({
                    contexte.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Codes de secours FluxLite :\n$texte"), "Enregistrer les codes"))
                }) { Text("Enregistrer") }
                TextButton(fermer) { Text("Je les ai notés") }
            }
        },
    )
}

@Composable
private fun MessageErreur(texte: String?) {
    if (!texte.isNullOrBlank()) Text(texte, color = Flux.c.danger, style = MaterialTheme.typography.bodyMedium)
}

private fun Toast(texte: String, contexte: android.content.Context) =
    android.widget.Toast.makeText(contexte, texte, android.widget.Toast.LENGTH_LONG).show()


/** Copie d'un secret : marqué « sensible » (masqué dans l'aperçu et l'historique du presse-papiers, que certains
 *  claviers synchronisent dans le cloud), puis effacé au bout d'une minute. */
fun copierSensible(contexte: android.content.Context, libelle: String, texte: String) {
    val pp = contexte.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(libelle, texte)
    clip.description.extras = android.os.PersistableBundle().apply {
        putBoolean(if (android.os.Build.VERSION.SDK_INT >= 33) android.content.ClipDescription.EXTRA_IS_SENSITIVE
                   else "android.content.extra.IS_SENSITIVE", true)
    }
    pp.setPrimaryClip(clip)
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        runCatching {
            if (pp.primaryClip?.getItemAt(0)?.text?.toString() == texte) {
                if (android.os.Build.VERSION.SDK_INT >= 28) pp.clearPrimaryClip()
                else pp.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }
    }, 60_000)
}
