package com.daoakashi.fluxlite.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.daoakashi.fluxlite.net.InfoServeur
import com.daoakashi.fluxlite.ui.CGU_VERSION
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.icons.Icone
import com.daoakashi.fluxlite.ui.theme.Flux

/** Conditions d'utilisation et information RGPD (version 2026-12 : comptes Flux, export encadré, suppression du compte). */
fun articlesCgu(info: InfoServeur?): List<Pair<String, String>> {
    val responsable = info?.responsable?.takeIf { it.isNotBlank() } ?: "l'entreprise qui exploite l'enregistreur Flux auquel vous accédez"
    val contact = info?.contact?.takeIf { it.isNotBlank() }?.let { " à l'adresse $it" } ?: " auprès de ce responsable"
    val duree = info?.conservationJournal ?: 7
    return listOf(
        "1. Objet" to "FluxLite permet aux personnes autorisées de voir en direct les caméras d'un système de " +
            "vidéosurveillance Flux, d'en recevoir les alertes et de consulter son journal. L'application fonctionne avec " +
            "un compte Flux et un enregistreur Flux privé ; elle n'est pas un service public.",
        "2. Compte et accès" to "Votre compte Flux est personnel. Le propriétaire d'un enregistreur (ou un administrateur) " +
            "vous invite et choisit vos droits et vos caméras ; il peut les changer ou les retirer à tout moment. Gardez " +
            "votre mot de passe secret et signalez toute utilisation suspecte. La double authentification est recommandée, " +
            "et obligatoire pour exporter des images.",
        "3. Usage des images et export" to "Les images montrent des personnes : ce sont des données personnelles. Elles ne " +
            "servent qu'à la mission de sécurité confiée par $responsable. Seules les personnes qui ont le droit " +
            "« Exporter » peuvent extraire une photo ou une vidéo, et seulement pour un motif prévu : police ou justice, " +
            "preuve d'un vol ou d'un sinistre, droit d'accès d'une personne filmée (les autres personnes floutées). Chaque " +
            "export est inscrit au registre de l'enregistreur (qui, quand, motif, destinataire) et la copie porte un " +
            "filigrane à votre nom ; elle s'efface de ce téléphone après 7 jours. Capturer ou filmer l'écran, publier une " +
            "image, la montrer à des tiers ou en garder une copie hors du motif est interdit et peut engager votre " +
            "responsabilité civile et pénale.",
        "4. Qui traite vos données" to "Le responsable des images est $responsable : les images, les vidéos et le " +
            "journal restent sur son enregistreur Flux (son PC). Votre compte Flux (nom, prénom, adresse mail, empreinte " +
            "chiffrée du mot de passe — jamais le mot de passe —, double authentification, appareils connectés, journal " +
            "d'audit des actions sur le compte) est géré par DMS Security, éditeur de Flux, pour le compte de ce " +
            "responsable, sur l'infrastructure de Cloudflare (données stockées dans l'Union européenne). Les mails " +
            "(codes, invitations, alertes si vous les activez) passent par un service de messagerie utilisé par DMS " +
            "Security. Aucune image n'est stockée chez DMS Security ; en accès hors WiFi, le flux chiffré transite par " +
            "un relais sans y être enregistré.",
        "5. Données de connexion" to "Pour sécuriser l'accès, sont aussi traités : modèle et version du téléphone, " +
            "version de FluxLite, adresse IP, dates de connexion, et sur l'enregistreur le journal des accès (qui a " +
            "regardé quelle caméra, quand). Base légale : exécution du contrat et intérêt légitime de sécurité. Le compte " +
            "est conservé tant qu'il existe ; le journal des accès un an au plus.",
        "6. Alertes et vidéos" to "Les alertes et leurs photos sont conservées $duree jour(s), les vidéos des passages " +
            "selon le réglage de l'enregistreur (un mois au plus, trois pour un lieu à risque), puis effacées. Rien " +
            "n'est enregistré dans la galerie du téléphone. Les captures d'écran sont bloquées par défaut et peuvent " +
            "être imposées par le propriétaire.",
        "7. Sécurité" to "Les échanges sont chiffrés (TLS) et liés à la clé unique de chaque enregistreur : FluxLite " +
            "refuse un enregistreur qui ne présente pas cette clé. Votre accès repose sur une clé propre à ce téléphone, " +
            "gardée dans le coffre-fort Android.",
        "8. Vos droits (RGPD)" to "Vous pouvez accéder à vos données, les rectifier, demander leur effacement, vous " +
            "opposer à leur traitement ou en demander la limitation. Pour supprimer votre compte : Compte › Supprimer mon " +
            "compte Flux (immédiat), ou demande écrite traitée sous 30 jours. Pour les images où vous apparaissez, " +
            "adressez-vous au responsable$contact. Vous pouvez saisir l'Autorité de protection des données (APD en " +
            "Belgique, CNIL en France).",
        "9. Responsabilité" to "DMS Security fournit le logiciel et ne contrôle ni les images ni les fichiers exportés : " +
            "leur usage engage le responsable du traitement et la personne qui les exporte. Une détection automatique " +
            "peut se tromper ; elle ne remplace pas le jugement humain. Rien dans ces conditions ne limite une " +
            "responsabilité que la loi interdit de limiter.",
        "10. Feedback" to "Le bouton Feedback ouvre votre messagerie ou GitHub avec un message que vous relisez avant de " +
            "l'envoyer ; rien n'est envoyé automatiquement. Il est adressé à l'éditeur (DMS Security).",
        "11. Logiciel libre" to "FluxLite est un logiciel libre (GNU AGPL-3.0) fourni sans garantie, développé avec l'aide " +
            "d'outils d'intelligence artificielle. Code source : github.com/Daoakashi/FluxLite.",
        "12. Évolution" to "Ces conditions peuvent évoluer ; la nouvelle version vous est présentée et doit être " +
            "acceptée pour continuer. Version $CGU_VERSION.",
    )
}

@Composable
fun EcranCgu(info: InfoServeur?, surAccepter: () -> Unit, surChangerServeur: (() -> Unit)?, surFermer: (() -> Unit)? = null) {
    val c = Flux.c
    var coche by rememberSaveable { mutableStateOf(false) }
    val lectureSeule = surFermer != null
    Box(Modifier.fillMaxSize().background(c.fond).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Conditions d'utilisation", style = MaterialTheme.typography.headlineMedium, color = c.texte)
                    Text(info?.nom?.let { "Serveur : $it" } ?: "FluxLite", style = MaterialTheme.typography.bodyMedium, color = c.texte2)
                }
                if (surFermer != null) BoutonIcone(surFermer) { Icone(Ico.FERMER) }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.accentDoux).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icone(Ico.BOUCLIER, taille = 26.dp, couleur = c.accentVif)
                        Spacer(Modifier.width(12.dp))
                        Text("En bref : un accès personnel, des images pour la sécurité uniquement, exportées seulement pour " +
                            "la police, une preuve ou un droit d'accès. Vous gardez tous vos droits RGPD.",
                            style = MaterialTheme.typography.bodyMedium, color = c.texte)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                items(articlesCgu(info)) { (titre, texte) ->
                    Column(Modifier.padding(vertical = 10.dp)) {
                        Text(titre, style = MaterialTheme.typography.titleSmall, color = c.texte)
                        Spacer(Modifier.height(4.dp))
                        Text(texte, style = MaterialTheme.typography.bodyMedium, color = c.texte2)
                    }
                }
            }
            if (!lectureSeule) {
                Column(Modifier.background(c.panneau).padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { coche = !coche }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(coche, { coche = it }, colors = CheckboxDefaults.colors(checkedColor = c.accent, uncheckedColor = c.texte3))
                        Text("J'ai lu les conditions d'utilisation et l'information sur mes données personnelles.",
                            style = MaterialTheme.typography.bodyMedium, color = c.texte)
                    }
                    Spacer(Modifier.height(10.dp))
                    Bouton("J'accepte les conditions d'utilisation", surAccepter, Modifier.fillMaxWidth(), icone = Ico.VERIF, actif = coche)
                    if (surChangerServeur != null) {
                        Spacer(Modifier.height(4.dp))
                        Bouton("Changer de serveur", surChangerServeur, Modifier.fillMaxWidth(), StyleBouton.FANTOME)
                    }
                }
            }
        }
    }
}
