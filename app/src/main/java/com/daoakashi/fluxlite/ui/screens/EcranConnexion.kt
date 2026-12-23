package com.daoakashi.fluxlite.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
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
private typealias TypeRemplissage = androidx.compose.ui.autofill.ContentType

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
private fun Fond(contenu: @Composable () -> Unit) {
    val c = Flux.c
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.accentDoux, c.fond, c.fond)))
            .windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp)) {
            contenu()
        }
    }
}

@Composable
private fun JaugeMotDePasse(mdp: String) {
    val c = Flux.c
    val (force, conseil) = forceMotDePasse(mdp)
    LinearProgressIndicator(
        progress = { force },
        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
        color = when { force < 0.4f -> c.danger; force < 0.75f -> c.attention; else -> c.succes },
        trackColor = c.surface2, strokeCap = StrokeCap.Round,
    )
    Text(conseil, style = MaterialTheme.typography.bodySmall, color = c.texte2)
}

// =====================================================================================================
// Compte Flux : connexion, création, confirmation par mail, double authentification, mot de passe oublié
// =====================================================================================================
@Composable
fun EcranBienvenue(vm: AppViewModel) {
    val c = Flux.c
    val ec by vm.compte.collectAsState()
    val occupe by vm.occupe.collectAsState()
    Fond {
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoVagues(taille = 52.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text("FluxLite", style = MaterialTheme.typography.headlineSmall, color = c.texte)
                Text("Vos enregistreurs Flux, partout", style = MaterialTheme.typography.bodyMedium, color = c.texte2)
            }
        }
        Spacer(Modifier.height(26.dp))
        if (ec.etape == "connexion" || ec.etape == "inscription") {
            Pilules(listOf("connexion" to "Se connecter", "inscription" to "Créer un compte"), ec.etape, { vm.etapeCompte(it) })
            Spacer(Modifier.height(20.dp))
        }
        ec.erreur?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = c.danger, modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp)).background(c.danger.copy(alpha = 0.1f)).padding(12.dp))
            Spacer(Modifier.height(12.dp))
        }
        AnimatedContent(ec.etape, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "compte") { etape ->
            when (etape) {
                "inscription" -> FormulaireInscription(vm, occupe)
                "verification" -> FormulaireCode(vm, occupe, ec.email)
                "deux_facteurs" -> FormulaireDeuxFacteurs(vm, occupe, ec.email, ec.motDePasse, ec.souvenir)
                "oubli", "oubli_code" -> FormulaireOubli(vm, occupe, ec.email, etape == "oubli_code")
                else -> FormulaireConnexion(vm, occupe, ec.email)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Un seul compte pour tous vos enregistreurs Flux. Pour voir les caméras d'un enregistreur, son propriétaire " +
            "saisit le code affiché sur le PC Flux, ou vous invite avec votre adresse.",
            style = MaterialTheme.typography.bodySmall, color = c.texte3)
    }
}

@Composable
private fun FormulaireConnexion(vm: AppViewModel, occupe: Boolean, mail0: String) {
    var mail by rememberSaveable(mail0) { mutableStateOf(mail0) }
    var mdp by rememberSaveable { mutableStateOf("") }
    var souvenir by rememberSaveable { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Champ(mail, { mail = it.trim() }, "Adresse mail", clavier = KeyboardType.Email, remplissage = TypeRemplissage.Username)
        Champ(mdp, { mdp = it }, "Mot de passe", motDePasse = true, remplissage = TypeRemplissage.Password)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { souvenir = !souvenir }) {
            androidx.compose.material3.Checkbox(souvenir, { souvenir = it })
            Column {
                Text("Se souvenir de moi", style = MaterialTheme.typography.bodyLarge, color = Flux.c.texte)
                Text(if (souvenir) "Vous restez connecté sur ce téléphone." else "Déconnexion automatique après 12 heures.",
                    style = MaterialTheme.typography.bodySmall, color = Flux.c.texte3)
            }
        }
        Bouton("Se connecter", { vm.connexionCompte(mail, mdp, souvenir = souvenir) }, Modifier.fillMaxWidth(),
            actif = RE_MAIL.matches(mail) && mdp.isNotEmpty(), chargement = occupe)
        Bouton("Mot de passe oublié ?", { vm.etapeCompte("oubli", mail) }, Modifier.fillMaxWidth(), StyleBouton.FANTOME)
    }
}

@Composable
private fun FormulaireInscription(vm: AppViewModel, occupe: Boolean) {
    val c = Flux.c
    var prenom by rememberSaveable { mutableStateOf("") }
    var nom by rememberSaveable { mutableStateOf("") }
    var mail by rememberSaveable { mutableStateOf("") }
    var mdp by rememberSaveable { mutableStateOf("") }
    var mdp2 by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Champ(prenom, { prenom = it }, "Prénom", Modifier.weight(1f), remplissage = TypeRemplissage.PersonFirstName)
            Champ(nom, { nom = it }, "Nom", Modifier.weight(1f), remplissage = TypeRemplissage.PersonLastName)
        }
        Champ(mail, { mail = it.trim() }, "Adresse mail", clavier = KeyboardType.Email, remplissage = TypeRemplissage.EmailAddress)
        Champ(mdp, { mdp = it }, "Mot de passe", motDePasse = true, remplissage = TypeRemplissage.NewPassword)
        JaugeMotDePasse(mdp)
        Champ(mdp2, { mdp2 = it }, "Confirmer le mot de passe", motDePasse = true, erreur = mdp2.isNotEmpty() && mdp2 != mdp,
            remplissage = TypeRemplissage.NewPassword)
        Text("En créant un compte, vous acceptez les conditions d'utilisation de Flux (DMS Security). Vos données de " +
            "compte sont hébergées dans l'Union européenne ; les images des caméras ne passent jamais par nos serveurs.",
            style = MaterialTheme.typography.bodySmall, color = c.texte3)
        Bouton("Créer mon compte", { vm.creerCompte(mail, mdp, prenom, nom) }, Modifier.fillMaxWidth(),
            actif = prenom.isNotBlank() && nom.isNotBlank() && RE_MAIL.matches(mail) && motDePasseAccepte(mdp) && mdp == mdp2,
            chargement = occupe)
    }
}

@Composable
private fun FormulaireCode(vm: AppViewModel, occupe: Boolean, mail: String) {
    val c = Flux.c
    var code by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icone(Ico.MAIL, taille = 22.dp, couleur = c.accentVif)
            Spacer(Modifier.width(8.dp))
            Text("Confirmez votre adresse", style = MaterialTheme.typography.titleMedium, color = c.texte)
        }
        Text("Un code à 6 chiffres vient d'être envoyé à $mail. Il est valable 15 minutes (pensez aux courriers indésirables).",
            style = MaterialTheme.typography.bodyMedium, color = c.texte2)
        Champ(code, { code = it.filter { ch -> ch.isDigit() }.take(6) }, "Code reçu par mail", clavier = KeyboardType.NumberPassword,
            remplissage = TypeRemplissage.SmsOtpCode)
        Bouton("Confirmer", { vm.verifierCode(code) }, Modifier.fillMaxWidth(), actif = code.length == 6, chargement = occupe)
        Bouton("Renvoyer un code", { vm.renvoyerCode() }, Modifier.fillMaxWidth(), StyleBouton.DISCRET, Ico.MAIL)
        Bouton("Retour", { vm.etapeCompte("connexion", mail) }, Modifier.fillMaxWidth(), StyleBouton.FANTOME, Ico.RETOUR)
    }
}

@Composable
private fun FormulaireDeuxFacteurs(vm: AppViewModel, occupe: Boolean, mail: String, mdp: String, souvenir: Boolean = true) {
    val c = Flux.c
    var code by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icone(Ico.BOUCLIER, taille = 22.dp, couleur = c.accentVif)
            Spacer(Modifier.width(8.dp))
            Text("Double authentification", style = MaterialTheme.typography.titleMedium, color = c.texte)
        }
        Text("Saisissez le code à 6 chiffres de votre appli d'authentification (Google Authenticator…), ou un de vos " +
            "codes de secours (XXXX-XXXX).", style = MaterialTheme.typography.bodyMedium, color = c.texte2)
        Champ(code, { code = it.take(12) }, "Code", clavier = KeyboardType.Ascii, remplissage = TypeRemplissage.SmsOtpCode)
        Bouton("Vérifier", { vm.connexionCompte(mail, mdp, code, souvenir) }, Modifier.fillMaxWidth(),
            actif = code.count { it.isLetterOrDigit() } >= 6, chargement = occupe)
        Bouton("Annuler", { vm.etapeCompte("connexion", mail) }, Modifier.fillMaxWidth(), StyleBouton.FANTOME)
    }
}

@Composable
private fun FormulaireOubli(vm: AppViewModel, occupe: Boolean, mail0: String, envoye: Boolean) {
    val c = Flux.c
    var mail by rememberSaveable(mail0) { mutableStateOf(mail0) }
    var code by rememberSaveable { mutableStateOf("") }
    var mdp by rememberSaveable { mutableStateOf("") }
    var mdp2 by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Mot de passe oublié", style = MaterialTheme.typography.titleMedium, color = c.texte)
        Text(if (!envoye) "Indiquez l'adresse de votre compte : si elle existe, un code à 6 chiffres y est envoyé (valable 15 minutes)."
            else "Saisissez le code reçu et votre nouveau mot de passe. Vos appareils seront déconnectés ; la double " +
                "authentification reste demandée.", style = MaterialTheme.typography.bodyMedium, color = c.texte2)
        Champ(mail, { if (!envoye) mail = it.trim() }, "Adresse mail", clavier = KeyboardType.Email, remplissage = TypeRemplissage.Username)
        if (!envoye) {
            Bouton("Recevoir un code", { vm.motDePasseOublie(mail) }, Modifier.fillMaxWidth(), actif = RE_MAIL.matches(mail),
                chargement = occupe, icone = Ico.MAIL)
        } else {
            Champ(code, { code = it.filter { ch -> ch.isDigit() }.take(6) }, "Code reçu par mail", clavier = KeyboardType.NumberPassword,
                remplissage = TypeRemplissage.SmsOtpCode)
            Champ(mdp, { mdp = it }, "Nouveau mot de passe", motDePasse = true, remplissage = TypeRemplissage.NewPassword)
            JaugeMotDePasse(mdp)
            Champ(mdp2, { mdp2 = it }, "Confirmer", motDePasse = true, erreur = mdp2.isNotEmpty() && mdp2 != mdp)
            Bouton("Changer le mot de passe", { vm.validerOubli(code, mdp) }, Modifier.fillMaxWidth(),
                actif = code.length == 6 && motDePasseAccepte(mdp) && mdp == mdp2, chargement = occupe)
            Bouton("Renvoyer un code", { vm.motDePasseOublie(mail) }, Modifier.fillMaxWidth(), StyleBouton.DISCRET)
        }
        Bouton("Retour à la connexion", { vm.etapeCompte("connexion", mail) }, Modifier.fillMaxWidth(), StyleBouton.FANTOME, Ico.RETOUR)
    }
}

// =====================================================================================================
// Entrée sur l'enregistreur courant (laissez-passer + clé de l'appareil) et prise de possession
// =====================================================================================================
@Composable
fun EcranConnexion(vm: AppViewModel) {
    val c = Flux.c
    val etat by vm.etat.collectAsState()
    val entree by vm.entree.collectAsState()
    val occupe by vm.occupe.collectAsState()
    var code by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(etat?.serveur?.cle) { vm.entrer() }
    Fond {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoVagues(taille = 46.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(etat?.serveur?.nom ?: "Flux", style = MaterialTheme.typography.titleLarge, color = c.texte)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icone(Ico.CADENAS, taille = 14.dp, couleur = c.succes)
                    Spacer(Modifier.width(5.dp))
                    Text("Clé de l'enregistreur vérifiée", style = MaterialTheme.typography.bodySmall, color = c.succes)
                }
            }
        }
        Spacer(Modifier.height(30.dp))
        val err = entree.erreur
        when {
            entree.enCours || (err == null) -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), color = c.accent, strokeWidth = 2.5.dp)
                Spacer(Modifier.width(12.dp))
                Text("Connexion sécurisée à l'enregistreur…", style = MaterialTheme.typography.bodyLarge, color = c.texte)
            }
            entree.statut == "non_membre" || entree.statut == "acces" || entree.statut == "code" -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Vous n'avez pas encore accès à cet enregistreur", style = MaterialTheme.typography.titleMedium, color = c.texte)
                if (entree.statut == "code") Text(err, style = MaterialTheme.typography.bodyMedium, color = c.danger)
                Text("Vous en êtes le propriétaire ? Saisissez le code de prise de possession affiché sur le PC Flux " +
                    "(page FluxLite). Sinon, demandez au propriétaire de vous inviter avec votre adresse mail.",
                    style = MaterialTheme.typography.bodyMedium, color = c.texte2)
                Champ(code, { code = it.uppercase().take(16) }, "Code (ex. K7QH-M3PX-W9TD)", clavier = KeyboardType.Ascii)
                Bouton("Je suis le propriétaire : valider le code", { vm.prendrePossession(code) }, Modifier.fillMaxWidth(),
                    actif = code.count { it.isLetterOrDigit() } >= 12, chargement = occupe, icone = Ico.CLE)
                Bouton("J'ai été invité : actualiser", { vm.chargerMoi(); vm.entrer() }, Modifier.fillMaxWidth(), StyleBouton.DISCRET, Ico.RECHARGER)
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when (entree.statut) {
                    "attente" -> "Enregistreur en attente d'activation"
                    "deja_detenu" -> "Cet enregistreur a déjà un propriétaire"
                    "revoque" -> "Accès retiré"
                    else -> "Connexion impossible"
                }, style = MaterialTheme.typography.titleMedium, color = c.texte)
                Text(err, style = MaterialTheme.typography.bodyMedium, color = c.texte2)
                Bouton("Réessayer", { vm.entrer() }, Modifier.fillMaxWidth(), icone = Ico.RECHARGER, chargement = entree.enCours)
            }
        }
        Spacer(Modifier.height(28.dp))
        val e = etat
        if (e != null && (e.ajoutDepuis != null || e.autres.any { it.jeton != null })) {
            Bouton("Retour à mes autres enregistreurs", {
                if (e.ajoutDepuis != null) vm.annulerAjout()
                else e.autres.firstOrNull { it.jeton != null }?.let { vm.basculerVers(it.serveur.cle) }
            }, Modifier.fillMaxWidth(), StyleBouton.DISCRET, Ico.RETOUR)
            Spacer(Modifier.height(8.dp))
        }
        Bouton("Choisir un autre enregistreur", { vm.oublierServeur() }, Modifier.fillMaxWidth(), StyleBouton.FANTOME, Ico.SERVEUR)
    }
}
