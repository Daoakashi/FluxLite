package com.daoakashi.fluxlite.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.daoakashi.fluxlite.securite.CleTelephone
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.icons.Icone
import com.daoakashi.fluxlite.ui.icons.LogoVagues
import com.daoakashi.fluxlite.ui.theme.Flux

private val RE_MAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$")

/** Force du mot de passe de 0 à 1, et le conseil correspondant (règles du serveur : 10 caractères, lettre et chiffre). */
fun forceMotDePasse(m: String): Pair<Float, String> {
    if (m.isEmpty()) return 0f to "Au moins 10 caractères, avec des lettres et des chiffres."
    var score = 0f
    if (m.length >= 10) score += 0.35f
    if (m.length >= 14) score += 0.15f
    if (m.any { it.isLetter() } && m.any { it.isDigit() }) score += 0.25f
    if (m.any { it.isUpperCase() } && m.any { it.isLowerCase() }) score += 0.1f
    if (m.any { !it.isLetterOrDigit() }) score += 0.15f
    val conseil = when {
        m.length < 10 -> "Encore ${10 - m.length} caractère(s) au minimum."
        !(m.any { it.isLetter() } && m.any { it.isDigit() }) -> "Ajoutez des lettres et des chiffres."
        score < 0.75f -> "Correct. Plus long ou avec un symbole, c'est encore mieux."
        else -> "Excellent mot de passe."
    }
    return score.coerceAtMost(1f) to conseil
}

fun motDePasseAccepte(m: String) = m.length >= 10 && m.any { it.isLetter() } && m.any { it.isDigit() }

@Composable
fun EcranConnexion(vm: AppViewModel) {
    val c = Flux.c
    val etat by vm.etat.collectAsState()
    val info by vm.info.collectAsState()
    val occupe by vm.occupe.collectAsState()
    val profilConnu by vm.profilConnu.collectAsState()
    var onglet by rememberSaveable { mutableStateOf(0) }
    var attente by rememberSaveable { mutableStateOf<String?>(null) }

    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.accentDoux, c.fond, c.fond)))
            .windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp)) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoVagues(taille = 46.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(etat?.serveur?.nom ?: "Flux", style = MaterialTheme.typography.titleLarge, color = c.texte)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icone(Ico.CADENAS, taille = 14.dp, couleur = c.succes)
                        Spacer(Modifier.width(5.dp))
                        Text("Connexion chiffrée · clé vérifiée", style = MaterialTheme.typography.bodySmall, color = c.succes)
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            val enCours by vm.connexionEnCours.collectAsState()
            if (enCours == null) {
                Pilules(listOf(0 to "Se connecter", 1 to "Créer un compte"), onglet, { onglet = it; attente = null })
                Spacer(Modifier.height(20.dp))
            }
            AnimatedContent(onglet, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "onglet") { o ->
                if (o == 0) FormulaireConnexion(vm, occupe, profilConnu?.mail.orEmpty())
                else if (attente != null) CompteEnAttente(attente!!) { onglet = 0; attente = null }
                else FormulaireInscription(vm, occupe, info?.inscription != false, profilConnu) { message, actif -> if (!actif) attente = message }
            }
            // Compte sur un autre PC Flux : ses informations sont reprises pour créer le compte ici en un geste
            val p = profilConnu
            if (onglet == 0 && p != null && info?.inscription != false) {
                Spacer(Modifier.height(12.dp))
                Bouton("Pas de compte ici ? Créer avec mes informations", { onglet = 1; attente = null },
                    Modifier.fillMaxWidth(), StyleBouton.DISCRET, Ico.PERSONNE)
                Text("${p.prenom} ${p.nom} · ${p.mail}. Si votre responsable a transféré votre compte, connectez-vous " +
                    "simplement avec le même mot de passe.", style = MaterialTheme.typography.bodySmall, color = c.texte3,
                    modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(24.dp))
            val e = etat
            if (e != null && (e.ajoutDepuis != null || e.autres.any { it.jeton != null })) {
                Bouton("Retour à mes autres serveurs", {
                    if (e.ajoutDepuis != null) vm.annulerAjout()
                    else e.autres.firstOrNull { it.jeton != null }?.let { vm.basculerVers(it.serveur.cle) }
                }, Modifier.fillMaxWidth(), StyleBouton.DISCRET, Ico.RETOUR)
                Spacer(Modifier.height(8.dp))
            }
            Bouton(if (e?.ajoutDepuis != null) "Choisir un autre serveur" else "Changer de serveur", { vm.oublierServeur() },
                Modifier.fillMaxWidth(), StyleBouton.FANTOME, Ico.SERVEUR)
        }
    }
}

@Composable
private fun FormulaireConnexion(vm: AppViewModel, occupe: Boolean, mailConnu: String) {
    val c = Flux.c
    val info by vm.info.collectAsState()
    val enCours by vm.connexionEnCours.collectAsState()
    var mail by rememberSaveable(mailConnu) { mutableStateOf(mailConnu) }
    var mdp by rememberSaveable { mutableStateOf("") }
    var rester by rememberSaveable { mutableStateOf(true) }
    var oubli by rememberSaveable { mutableStateOf(false) }

    val cc = enCours
    if (cc != null) {
        when (cc.etape) {
            "nouveau_mot_de_passe" -> EtapeNouveauMotDePasse(vm, cc, occupe)
            "deux_facteurs" -> EtapeDeuxFacteurs(vm, cc, occupe)
        }
        return
    }
    if (oubli) {
        FormulaireOubli(vm, occupe, mail) { m -> oubli = false; mail = m; mdp = "" }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Champ(mail, { mail = it.trim() }, "Adresse mail", clavier = KeyboardType.Email,
            remplissage = androidx.compose.ui.autofill.ContentType.Username)
        Champ(mdp, { mdp = it }, "Mot de passe", motDePasse = true,
            remplissage = androidx.compose.ui.autofill.ContentType.Password)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { rester = !rester }
            .padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(rester, { rester = it }, colors = CheckboxDefaults.colors(checkedColor = c.accent, uncheckedColor = c.texte2))
            Column(Modifier.weight(1f)) {
                Text("Se souvenir de moi", style = MaterialTheme.typography.bodyMedium, color = c.texte)
                Text(if (rester) "Reste connecté sur ce téléphone" else "Session de 12 h seulement (téléphone partagé)",
                    style = MaterialTheme.typography.bodySmall, color = c.texte3)
            }
        }
        Bouton("Se connecter", { vm.connexion(mail, mdp, rester) }, Modifier.fillMaxWidth(),
            actif = RE_MAIL.matches(mail) && mdp.isNotEmpty(), chargement = occupe)
        if (info?.motDePasseOublie == true) {
            Bouton("Mot de passe oublié ?", { oubli = true }, Modifier.fillMaxWidth(), StyleBouton.FANTOME)
        } else {
            Text("Mot de passe oublié ? Demandez à votre responsable un mot de passe provisoire (Flux, ou un " +
                "administrateur depuis FluxLite).", style = MaterialTheme.typography.bodySmall, color = c.texte3,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun dateHeure(t: Double?): String = if (t == null || t <= 0) "—" else
    java.text.SimpleDateFormat("d MMM yyyy à HH:mm", java.util.Locale.FRANCE).format(java.util.Date((t * 1000).toLong()))

/** Première connexion avec un mot de passe provisoire : la personne choisit le sien. */
@Composable
private fun EtapeNouveauMotDePasse(vm: AppViewModel, cc: com.daoakashi.fluxlite.ui.ConnexionEnCours, occupe: Boolean) {
    val c = Flux.c
    var mdp by rememberSaveable { mutableStateOf("") }
    var mdp2 by rememberSaveable { mutableStateOf("") }
    val (force, conseil) = forceMotDePasse(mdp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Choisissez votre mot de passe", style = MaterialTheme.typography.titleMedium, color = c.texte)
        Text("Vous vous êtes connecté avec un mot de passe provisoire" +
            (cc.reponse.expireLe?.let { " (valable jusqu'au ${dateHeure(it)})" } ?: "") +
            ". Il ne sert qu'une fois : choisissez maintenant le vôtre.", style = MaterialTheme.typography.bodyMedium, color = c.texte2)
        cc.erreur?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.danger) }
        Champ(mdp, { mdp = it }, "Nouveau mot de passe", motDePasse = true,
            remplissage = androidx.compose.ui.autofill.ContentType.NewPassword)
        LinearProgressIndicator(
            progress = { force },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
            color = when { force < 0.4f -> c.danger; force < 0.75f -> c.attention; else -> c.succes },
            trackColor = c.surface2, strokeCap = StrokeCap.Round,
        )
        Text(conseil, style = MaterialTheme.typography.bodySmall, color = c.texte2)
        Champ(mdp2, { mdp2 = it }, "Confirmer", motDePasse = true, erreur = mdp2.isNotEmpty() && mdp2 != mdp,
            remplissage = androidx.compose.ui.autofill.ContentType.NewPassword)
        Bouton("Continuer", { vm.choisirNouveauMotDePasse(mdp) }, Modifier.fillMaxWidth(),
            actif = motDePasseAccepte(mdp) && mdp == mdp2, chargement = occupe)
        Bouton("Annuler", { vm.annulerConnexion() }, Modifier.fillMaxWidth(), StyleBouton.FANTOME)
    }
}

/** Double authentification : clé du téléphone (empreinte), appli d'authentification, code par e-mail ou de secours. */
@Composable
private fun EtapeDeuxFacteurs(vm: AppViewModel, cc: com.daoakashi.fluxlite.ui.ConnexionEnCours, occupe: Boolean) {
    val c = Flux.c
    val contexte = LocalContext.current
    val portee = rememberCoroutineScope()
    val etat by vm.etat.collectAsState()
    val r = cc.reponse
    // la clé de CE téléphone, si le serveur la connaît
    val alias = remember(etat?.serveur?.cle, cc.mail) { CleTelephone.alias(etat?.serveur?.cle.orEmpty(), cc.mail) }
    val maCle = remember(r.cles, alias) {
        val e = if (CleTelephone.existe(alias)) CleTelephone.empreinte(alias) else null
        r.cles.firstOrNull { e != null && it.empreinte == e }
    }
    val methodes = buildList {
        if (maCle != null && r.defi != null) add("cle")
        if ("totp" in r.methodes) add("totp")
        if ("mail" in r.methodes) add("mail")
        add("secours")
    }
    var methode by rememberSaveable(methodes.first()) { mutableStateOf(methodes.first()) }
    var code by rememberSaveable { mutableStateOf("") }
    val noms = mapOf("cle" to "Empreinte", "totp" to "Appli", "mail" to "E-mail", "secours" to "Secours")

    fun signer() {
        val k = maCle ?: return
        val defi = r.defi ?: return
        portee.launch {
            try {
                val sig = CleTelephone.signer(contexte, alias, "fluxlite-connexion:$defi:${cc.mail.lowercase()}",
                    "Connexion à ${etat?.serveur?.nom ?: "Flux"}", cc.mail)
                vm.envoyerSignature(k.id, defi, sig)
            } catch (_: CleTelephone.Annulee) {
            } catch (e: Exception) {
                vm.messages.tryEmit(e.message ?: "Empreinte impossible.")
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icone(Ico.BOUCLIER, taille = 22.dp, couleur = c.accentVif)
            Spacer(Modifier.width(8.dp))
            Text("Double authentification", style = MaterialTheme.typography.titleMedium, color = c.texte)
        }
        Text("Confirmez qu'il s'agit bien de vous.", style = MaterialTheme.typography.bodyMedium, color = c.texte2)
        if (methodes.size > 1) Pilules(methodes.map { it to (noms[it] ?: it) }, methode, { methode = it; code = "" })
        cc.erreur?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.danger) }
        when (methode) {
            "cle" -> {
                Text("Touchez le capteur d'empreinte : la clé de ce téléphone (${maCle?.nom}) confirme la connexion.",
                    style = MaterialTheme.typography.bodySmall, color = c.texte2)
                Bouton("Utiliser mon empreinte", { signer() }, Modifier.fillMaxWidth(), icone = Ico.CLE, chargement = occupe)
                LaunchedEffect(Unit) { signer() }
            }
            else -> {
                Text(when (methode) {
                    "totp" -> "Le code à 6 chiffres affiché par votre appli d'authentification (Google Authenticator…)."
                    "mail" -> "Un code à 6 chiffres envoyé à ${r.mailMasque ?: "votre adresse"}, valable 10 minutes."
                    else -> "Un de vos codes de secours (XXXX-XXXX). Chacun ne sert qu'une fois."
                }, style = MaterialTheme.typography.bodySmall, color = c.texte2)
                if (methode == "mail") Bouton("M'envoyer un code", { vm.demanderCodeMail() }, Modifier.fillMaxWidth(),
                    StyleBouton.DISCRET, Ico.MAIL)
                Champ(code, { code = it.take(12) }, if (methode == "secours") "Code de secours" else "Code",
                    clavier = if (methode == "secours") KeyboardType.Ascii else KeyboardType.NumberPassword,
                    remplissage = androidx.compose.ui.autofill.ContentType.SmsOtpCode)
                Bouton("Vérifier", { vm.envoyerCode(methode, code) }, Modifier.fillMaxWidth(),
                    actif = code.count { it.isLetterOrDigit() } >= 6, chargement = occupe)
            }
        }
        if ("cle" in r.methodes && maCle == null) Text("La clé d'un autre téléphone protège aussi ce compte : utilisez-la " +
            "sur ce téléphone-là, ou un autre moyen ici.", style = MaterialTheme.typography.bodySmall, color = c.texte3)
        Bouton("Annuler", { vm.annulerConnexion() }, Modifier.fillMaxWidth(), StyleBouton.FANTOME)
    }
}

/** Mot de passe oublié : code à 6 chiffres reçu par e-mail, puis nouveau mot de passe. */
@Composable
private fun FormulaireOubli(vm: AppViewModel, occupe: Boolean, mail0: String, retour: (String) -> Unit) {
    val c = Flux.c
    var mail by rememberSaveable { mutableStateOf(mail0) }
    var envoye by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var mdp by rememberSaveable { mutableStateOf("") }
    var mdp2 by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Mot de passe oublié", style = MaterialTheme.typography.titleMedium, color = c.texte)
        Text(if (!envoye) "Indiquez l'adresse de votre compte : si elle existe, un code à 6 chiffres y est envoyé (valable 15 minutes)."
            else "Saisissez le code reçu et votre nouveau mot de passe. Vos appareils seront déconnectés ; la double " +
                "authentification reste active.", style = MaterialTheme.typography.bodyMedium, color = c.texte2)
        Champ(mail, { if (!envoye) mail = it.trim() }, "Adresse mail", clavier = KeyboardType.Email,
            remplissage = androidx.compose.ui.autofill.ContentType.Username)
        if (!envoye) {
            Bouton("Recevoir un code", { vm.motDePasseOublie(mail) { envoye = true } }, Modifier.fillMaxWidth(),
                actif = RE_MAIL.matches(mail), chargement = occupe, icone = Ico.MAIL)
        } else {
            Champ(code, { code = it.filter { ch -> ch.isDigit() }.take(6) }, "Code reçu par e-mail", clavier = KeyboardType.NumberPassword,
                remplissage = androidx.compose.ui.autofill.ContentType.SmsOtpCode)
            Champ(mdp, { mdp = it }, "Nouveau mot de passe", motDePasse = true, aide = forceMotDePasse(mdp).second,
                remplissage = androidx.compose.ui.autofill.ContentType.NewPassword)
            Champ(mdp2, { mdp2 = it }, "Confirmer", motDePasse = true, erreur = mdp2.isNotEmpty() && mdp2 != mdp)
            Bouton("Changer le mot de passe", { vm.validerOubli(mail, code, mdp) { retour(mail) } }, Modifier.fillMaxWidth(),
                actif = code.length == 6 && motDePasseAccepte(mdp) && mdp == mdp2, chargement = occupe)
            Bouton("Renvoyer un code", { vm.motDePasseOublie(mail) {} }, Modifier.fillMaxWidth(), StyleBouton.DISCRET)
        }
        Bouton("Retour à la connexion", { retour(mail) }, Modifier.fillMaxWidth(), StyleBouton.FANTOME, Ico.RETOUR)
    }
}

@Composable
private fun FormulaireInscription(vm: AppViewModel, occupe: Boolean, ouvertes: Boolean,
                                  connu: com.daoakashi.fluxlite.net.Profil?, surCree: (String, Boolean) -> Unit) {
    val c = Flux.c
    if (!ouvertes) {
        MessageVide(Ico.CADENAS, "Inscriptions fermées", "Ce serveur n'accepte pas les inscriptions depuis le téléphone. " +
            "Demandez à votre responsable de créer votre compte dans Flux.")
        return
    }
    var prenom by rememberSaveable(connu?.id) { mutableStateOf(connu?.prenom.orEmpty()) }
    var nom by rememberSaveable(connu?.id) { mutableStateOf(connu?.nom.orEmpty()) }
    var mail by rememberSaveable(connu?.id) { mutableStateOf(connu?.mail.orEmpty()) }
    var societe by rememberSaveable(connu?.id) { mutableStateOf(connu?.let { it.societe.ifBlank { it.entreprise.orEmpty() } }.orEmpty()) }
    var mdp by rememberSaveable { mutableStateOf("") }
    var mdp2 by rememberSaveable { mutableStateOf("") }
    val (force, conseil) = forceMotDePasse(mdp)
    val valide = prenom.isNotBlank() && nom.isNotBlank() && RE_MAIL.matches(mail) && motDePasseAccepte(mdp) && mdp == mdp2
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Champ(prenom, { prenom = it }, "Prénom", Modifier.weight(1f))
            Champ(nom, { nom = it }, "Nom", Modifier.weight(1f))
        }
        Champ(mail, { mail = it.trim() }, "Adresse mail", clavier = KeyboardType.Email,
            erreur = mail.isNotEmpty() && !RE_MAIL.matches(mail))
        Champ(societe, { societe = it }, "Société (votre employeur ou client)",
            aide = "Aide votre responsable à vous rattacher aux bonnes caméras.")
        Champ(mdp, { mdp = it }, "Mot de passe", motDePasse = true)
        LinearProgressIndicator(
            progress = { force },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
            color = when { force < 0.4f -> c.danger; force < 0.75f -> c.attention; else -> c.succes },
            trackColor = c.surface2,
            strokeCap = StrokeCap.Round,
        )
        Text(conseil, style = MaterialTheme.typography.bodySmall, color = c.texte2)
        Champ(mdp2, { mdp2 = it }, "Confirmer le mot de passe", motDePasse = true,
            erreur = mdp2.isNotEmpty() && mdp2 != mdp, aide = if (mdp2.isNotEmpty() && mdp2 != mdp) "Les deux mots de passe diffèrent." else null)
        Spacer(Modifier.height(6.dp))
        Bouton("Créer mon compte", { vm.inscription(mail, mdp, nom, prenom, societe, surCree) }, Modifier.fillMaxWidth(),
            actif = valide, chargement = occupe, icone = Ico.PERSONNE)
        Text("En créant un compte, vous confirmez avoir accepté les conditions d'utilisation de FluxLite.",
            style = MaterialTheme.typography.bodySmall, color = c.texte3)
    }
}

@Composable
private fun CompteEnAttente(message: String, retour: () -> Unit) {
    MessageVide(Ico.HORLOGE, "Compte créé", message) {
        Bouton("J'ai été validé : me connecter", retour, style = StyleBouton.DISCRET)
    }
}
