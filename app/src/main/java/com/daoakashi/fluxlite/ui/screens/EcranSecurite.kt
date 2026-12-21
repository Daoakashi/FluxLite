package com.daoakashi.fluxlite.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import com.daoakashi.fluxlite.net.PreparationTotp
import com.daoakashi.fluxlite.securite.CleTelephone
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.theme.Flux
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Réglage de sécurité à confirmer par le mot de passe. */
private data class ADemander(val titre: String, val texte: String, val action: suspend (String) -> Unit)

/**
 * Compte › Double authentification : clé du téléphone (empreinte), appli d'authentification, code par e-mail,
 * codes de secours. Chaque changement demande le mot de passe (téléphone prêté, session volée…).
 */
@Composable
fun CarteDoubleAuthentification(vm: AppViewModel) {
    val c = Flux.c
    val contexte = LocalContext.current
    val portee = rememberCoroutineScope()
    val st by vm.securite.collectAsState()
    val etat by vm.etat.collectAsState()
    val profil by vm.profil.collectAsState()
    val codes by vm.codesSecours.collectAsState()
    var demande by remember { mutableStateOf<ADemander?>(null) }
    var totp by remember { mutableStateOf<PreparationTotp?>(null) }
    LaunchedEffect(profil?.id) { vm.chargerSecurite() }

    val s = st ?: return  // PC Flux plus ancien que 0.15 : pas de double authentification
    val mail = profil?.mail.orEmpty()
    val alias = remember(etat?.serveur?.cle, mail) { CleTelephone.alias(etat?.serveur?.cle.orEmpty(), mail) }
    val empreinteLocale = remember(alias, s.cles) { if (CleTelephone.existe(alias)) CleTelephone.empreinte(alias) else null }
    val maCle = s.cles.firstOrNull { it.empreinte == empreinteLocale }
    val autresCles = s.cles.filter { it != maCle }
    val cleDispo = CleTelephone.prise(contexte)

    Section("Double authentification")
    Carte {
        if (s.requis && !s.actif) {
            Text("Votre responsable demande la double authentification pour ce compte : activez au moins un moyen ci-dessous.",
                style = MaterialTheme.typography.bodyMedium, color = c.danger,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.danger.copy(alpha = 0.1f)).padding(12.dp))
            Spacer(Modifier.height(8.dp))
        }
        Text("En plus du mot de passe, un second élément que vous seul avez est demandé à chaque connexion.",
            style = MaterialTheme.typography.bodySmall, color = c.texte2, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))

        LigneReglage(Ico.CLE, "Clé du téléphone + empreinte",
            when {
                maCle != null -> "Activée sur ce téléphone · le plus simple"
                !cleDispo -> CleTelephone.pourquoiIndisponible(contexte)
                else -> "Votre empreinte suffit, sans code à recopier"
            }) {
            Interrupteur(maCle != null) { activer ->
                if (activer && cleDispo) demande = ADemander("Activer la clé de ce téléphone",
                    "FluxLite crée une clé dans le coffre sécurisé du téléphone ; elle ne sert qu'après votre empreinte.") { mdp ->
                    val pub = CleTelephone.creer(alias)
                    vm.reglerSecurite("cles", mdp, buildJsonObject {
                        put("nom", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")
                        put("cle_publique", pub)
                    })
                }
                else if (!activer && maCle != null) demande = ADemander("Retirer la clé de ce téléphone", "") { mdp ->
                    vm.reglerSecurite("cles/supprimer", mdp, buildJsonObject { put("id", maCle.id) }) { CleTelephone.supprimer(alias) }
                }
                else if (!cleDispo) vm.messages.tryEmit(CleTelephone.pourquoiIndisponible(contexte))
            }
        }
        for (k in autresCles) {
            LigneReglage(Ico.TELEPHONE, k.nom.ifBlank { "Autre téléphone" }, "Clé d'un autre appareil · toucher pour la retirer",
                onClick = {
                    demande = ADemander("Retirer la clé « ${k.nom} » ?", "Ce téléphone-là ne pourra plus confirmer vos connexions.") { mdp ->
                        vm.reglerSecurite("cles/supprimer", mdp, buildJsonObject { put("id", k.id) })
                    }
                })
        }
        LigneReglage(Ico.BOUCLIER, "Appli d'authentification",
            if (s.totp) "Activée · Google Authenticator, Microsoft Authenticator…" else "Code à 6 chiffres qui change toutes les 30 s") {
            Interrupteur(s.totp) { activer ->
                if (activer) vm.preparerTotp { totp = it }
                else demande = ADemander("Retirer l'appli d'authentification", "") { mdp -> vm.reglerSecurite("totp/desactiver", mdp) }
            }
        }
        LigneReglage(Ico.MAIL, "Code par e-mail",
            if (!s.mailPossible) "Indisponible : les mails ne sont pas réglés sur ce PC Flux"
            else if (s.mail) "Activé · envoyé à ${s.mailMasque}" else "Un code à chaque connexion, envoyé à ${s.mailMasque}") {
            Interrupteur(s.mail) { activer ->
                if (s.mailPossible || !activer) demande = ADemander(if (activer) "Activer le code par e-mail" else "Retirer le code par e-mail", "") { mdp ->
                    vm.reglerSecurite("double_mail", mdp, buildJsonObject { put("actif", activer) })
                }
            }
        }
        if (s.actif) {
            HorizontalDivider(color = c.trait.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 6.dp))
            LigneReglage(Ico.CLE, "Codes de secours", "${s.codesSecours} restant(s) · si vous perdez votre téléphone",
                onClick = {
                    demande = ADemander("Nouveaux codes de secours ?", "Les anciens codes ne fonctionneront plus.") { mdp ->
                        vm.reglerSecurite("codes_secours", mdp)
                    }
                })
        }
    }

    demande?.let { d ->
        DialogueConfirmerMdp(d.titre, d.texte, { demande = null }) { mdp ->
            demande = null
            portee.launch {
                try {
                    d.action(mdp)
                } catch (e: Exception) {
                    vm.messages.tryEmit(e.message ?: "Impossible.")
                }
            }
        }
    }
    totp?.let { p -> DialogueTotp(p, { totp = null }) { code, mdp ->
        vm.reglerSecurite("totp/activer", mdp, buildJsonObject { put("code", code) }) { totp = null }
    } }
    codes?.let { liste -> DialogueCodesSecours(liste) { vm.codesSecours.value = null } }
}

@Composable
private fun DialogueConfirmerMdp(titre: String, texte: String, fermer: () -> Unit, valider: (String) -> Unit) {
    val c = Flux.c
    var mdp by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = fermer, containerColor = c.panneau,
        title = { Text(titre, color = c.texte) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (texte.isNotBlank()) Text(texte, color = c.texte2)
                Champ(mdp, { mdp = it }, "Votre mot de passe", motDePasse = true,
                    remplissage = androidx.compose.ui.autofill.ContentType.Password)
            }
        },
        confirmButton = { TextButton({ valider(mdp) }, enabled = mdp.isNotEmpty()) { Text("Confirmer") } },
        dismissButton = { TextButton(fermer) { Text("Annuler", color = c.texte2) } },
    )
}

@Composable
private fun DialogueTotp(p: PreparationTotp, fermer: () -> Unit, valider: (String, String) -> Unit) {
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
                    contexte.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Clé FluxLite", p.secret))
                }) { Text("Copier la clé") }
                Text("2. Saisissez le code à 6 chiffres qu'elle affiche, et votre mot de passe.", color = c.texte2)
                Champ(code, { code = it.filter { ch -> ch.isDigit() }.take(6) }, "Code à 6 chiffres", clavier = KeyboardType.NumberPassword)
                Champ(mdp, { mdp = it }, "Votre mot de passe", motDePasse = true,
                    remplissage = androidx.compose.ui.autofill.ContentType.Password)
            }
        },
        confirmButton = { TextButton({ valider(code, mdp) }, enabled = code.length == 6 && mdp.isNotEmpty()) { Text("Activer") } },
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
                    contexte.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Codes de secours", texte))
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

private fun Toast(texte: String, contexte: android.content.Context) =
    android.widget.Toast.makeText(contexte, texte, android.widget.Toast.LENGTH_LONG).show()
