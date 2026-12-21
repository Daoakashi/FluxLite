package com.daoakashi.fluxlite.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val JsonFlux = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    encodeDefaults = true
}

@Serializable
data class InfoServeur(
    val nom: String = "Flux",
    val api: Int = 1,
    @SerialName("version_flux") val versionFlux: String = "",
    val inscription: Boolean = true,
    @SerialName("validation_manuelle") val validationManuelle: Boolean = true,
    @SerialName("cgu_version") val cguVersion: String = "",
    val responsable: String = "",
    val contact: String = "",
    @SerialName("conservation_journal") val conservationJournal: Int = 7,
    val fonctions: List<String> = emptyList(),
    /** Relais choisi par ce PC Flux (vide = celui publié sur le site). */
    val relais: String = "",
    @SerialName("relais_actif") val relaisActif: Boolean = false,
    /** Plugins de Flux qui ont une interface dans FluxLite (Flux 0.14+). */
    val plugins: List<PluginServeur> = emptyList(),
    /** Flux 0.15+ : code par e-mail possible (mails réglés sur le PC Flux). */
    @SerialName("mot_de_passe_oublie") val motDePasseOublie: Boolean = false,
) {
    val armement get() = plugins.any { it.id == PLUGIN_ARMEMENT }
}

const val PLUGIN_ARMEMENT = "clavier-armement"

@Serializable
data class PluginServeur(val id: String, val nom: String = "", val version: String = "")

/** Secteur du plugin « Clavier d'armement » de Flux (la configuration se fait sur le PC Flux). */
@Serializable
data class SecteurArmement(
    val id: String,
    val nom: String,
    val mode: String = "alertes",          // alertes | intrusion
    val etat: String = "desarme",          // desarme | sortie | arme | entree | alarme
    val libelle: String = "",
    val reste: Int = 0,                    // secondes restantes (délai de sortie / d'entrée)
    val total: Int = 0,
    val cameras: List<String> = emptyList(),
    val contacts: Int = 0,
    val origine: String = "",
    /** Secondes de sirène restantes sur le PC Flux (plugin 1.2+). */
    val sirene: Int = 0,
)

@Serializable
data class SignalPlugin(val version: Long = 0)

@Serializable
data class EtatArmement(
    val secteurs: List<SecteurArmement> = emptyList(),
    val bloque: Int = 0,
    val codes: Boolean = true,
    @SerialName("longueur_code") val longueurCode: List<Int> = listOf(4, 8),
    val message: String? = null,
    val utilisateur: String? = null,
)

@Serializable
data class SessionAppareil(
    val id: Int,
    @SerialName("cree_le") val creeLe: Double = 0.0,
    @SerialName("expire_le") val expireLe: Double = 0.0,
    val activite: Double = 0.0,
    val appareil: String? = null,
    val ip: String? = null,
    val courante: Boolean = false,
)

@Serializable
data class Profil(
    val id: Int,
    val mail: String,
    val nom: String,
    val prenom: String,
    val societe: String = "",
    val entreprise: String? = null,
    val statut: String = "actif",
    @SerialName("cree_le") val creeLe: Double = 0.0,
    @SerialName("derniere_connexion") val derniereConnexion: Double? = null,
    @SerialName("cgu_version") val cguVersion: String? = null,
    @SerialName("cgu_a_jour") val cguAJour: Boolean = true,
    val sessions: List<SessionAppareil> = emptyList(),
    val serveur: String = "",
    val pilotage: Boolean = false,
    // --- Flux 0.15+ : rôle, mot de passe provisoire, double authentification ---
    val role: String = "utilisateur",
    val admin: Boolean = false,
    @SerialName("changer_mot_de_passe") val changerMotDePasse: Boolean = false,
    @SerialName("provisoire_expire") val provisoireExpire: Double? = null,
    @SerialName("deux_facteurs") val deuxFacteurs: List<String> = emptyList(),
    @SerialName("deux_facteurs_requis") val deuxFacteursRequis: Boolean = false,
    @SerialName("demandes_en_attente") val demandesEnAttente: Int = 0,
) {
    val initiales get() = "${prenom.firstOrNull() ?: ' '}${nom.firstOrNull() ?: ' '}".trim().uppercase()
}

@Serializable
data class Camera(
    val id: String,
    val nom: String,
    val etat: String = "arret",
    val personnes: Int = 0,
    val fps: Double = 0.0,
    val resolution: String? = null,
    val detection: Boolean = true,
    /** Nom du PC Flux, affiché quand plusieurs serveurs sont suivis (rempli par l'application). */
    val serveur: String = "",
) {
    val enDirect get() = etat == "direct" || etat == "alerte"
}

@Serializable
data class ListeCameras(
    val cameras: List<Camera> = emptyList(),
    val serveur: String = "",
    val entreprise: Boolean = true,
    val detection: Boolean = true,
    val pilotage: Boolean = false,
)

/** Pilotage à distance de Flux (serveur Flux 0.9 et plus, compte autorisé). */
@Serializable
data class CameraPilotee(val id: String, val nom: String, val detection: Boolean = true,
                         @SerialName("en_marche") val enMarche: Boolean = false)

@Serializable
data class CanalFlux(val cle: String, val nom: String, val actif: Boolean = false, val configure: Boolean = true)

/** Plage horaire de la détection (Flux 0.10.1 et plus). jours : 0 = lundi … 6 = dimanche. */
@Serializable
data class PlageHoraire(
    val actif: Boolean = false,
    val debut: String = "06:00",
    val fin: String = "22:00",
    val jours: List<Int> = listOf(0, 1, 2, 3, 4, 5, 6),
)

@Serializable
data class EtatPilotage(
    val detection: Boolean = true,
    val cameras: List<CameraPilotee> = emptyList(),
    val canaux: List<CanalFlux> = emptyList(),
    /** null : PC Flux plus ancien que 0.10.1 (pas de plage horaire). */
    val horaire: PlageHoraire? = null,
    @SerialName("horaire_texte") val horaireTexte: String = "",
    @SerialName("hors_plage") val horsPlage: Boolean = false,
)

@Serializable
data class Evenement(
    val id: Long,
    val heure: Double,
    val camera: String,
    @SerialName("camera_id") val cameraId: String = "",
    val texte: String = "",
    val niveau: String = "alerte",
    val prioritaire: Boolean = false,
    val photo: Boolean = false,
    /** Clé et nom du PC Flux d'origine (remplis par l'application quand plusieurs serveurs sont suivis). */
    val srv: String = "",
    val serveur: String = "",
)

@Serializable
data class Journal(val journal: List<Evenement> = emptyList(), val dernier: Long = 0)

@Serializable
data class Attente(val evenements: List<Evenement> = emptyList(), val dernier: Long = 0)

/**
 * Réponse de /connexion. Flux 0.15+ peut demander une étape de plus avant d'ouvrir la session :
 * « nouveau_mot_de_passe » (mot de passe provisoire) ou « deux_facteurs » (double authentification).
 */
@Serializable
data class ReponseConnexion(
    val jeton: String? = null,
    val compte: Profil? = null,
    val etape: String? = null,
    val message: String? = null,
    @SerialName("expire_le") val expireLe: Double? = null,
    val methodes: List<String> = emptyList(),
    val defi: String? = null,
    val cles: List<CleConnue> = emptyList(),
    @SerialName("mail_masque") val mailMasque: String? = null,
)

@Serializable
data class CleConnue(val id: Int, val nom: String = "", val empreinte: String = "",
                     @SerialName("cree_le") val creeLe: Double = 0.0,
                     @SerialName("dernier_usage") val dernierUsage: Double? = null)

/** Compte › Double authentification. */
@Serializable
data class EtatSecurite(
    val totp: Boolean = false,
    val mail: Boolean = false,
    @SerialName("mail_possible") val mailPossible: Boolean = false,
    @SerialName("mail_masque") val mailMasque: String = "",
    val cles: List<CleConnue> = emptyList(),
    @SerialName("codes_secours") val codesSecours: Int = 0,
    val requis: Boolean = false,
    val politique: String = "facultative",
) {
    val actif get() = totp || mail || cles.isNotEmpty()
}

@Serializable
data class PreparationTotp(val secret: String, @SerialName("secret_groupe") val secretGroupe: String = "",
                           val lien: String = "")

@Serializable
data class ReponseSecurite(
    val message: String? = null,
    @SerialName("codes_secours_nouveaux") val codesSecoursNouveaux: List<String>? = null,
    val totp: Boolean = false,
    val mail: Boolean = false,
    val cles: List<CleConnue> = emptyList(),
)

@Serializable
data class ReponseCode(val ok: Boolean = false, val message: String? = null,
                       @SerialName("mail_masque") val mailMasque: String? = null, val envoi: Boolean = true)

// --- administration d'un PC Flux (comptes « Administrateur », Flux 0.15+) ---
@Serializable
data class CompteAdmin(
    val id: Int,
    val mail: String,
    val nom: String = "",
    val prenom: String = "",
    val societe: String = "",
    @SerialName("entreprise_id") val entrepriseId: Int? = null,
    val entreprise: String? = null,
    val statut: String = "actif",
    val role: String = "utilisateur",
    val pilotage: Boolean = false,
    @SerialName("cree_le") val creeLe: Double = 0.0,
    @SerialName("derniere_connexion") val derniereConnexion: Double? = null,
    val appareil: String? = null,
    val sessions: Int = 0,
    @SerialName("provisoire_expire") val provisoireExpire: Double? = null,
    @SerialName("deux_facteurs") val deuxFacteurs: Boolean = false,
) {
    val nomComplet get() = "$prenom $nom".trim().ifBlank { mail }
}

@Serializable
data class EntrepriseAdmin(val id: Int, val nom: String)

@Serializable
data class EtatAdmin(
    val serveur: String = "",
    val comptes: List<CompteAdmin> = emptyList(),
    val entreprises: List<EntrepriseAdmin> = emptyList(),
    val attente: Int = 0,
    @SerialName("provisoire_heures") val provisoireHeures: Int = 72,
)

@Serializable
data class ReponseAdmin(
    val ok: Boolean = false,
    val message: String? = null,
    val compte: CompteAdmin? = null,
    @SerialName("mot_de_passe_provisoire") val motDePasseProvisoire: String? = null,
    @SerialName("expire_le") val expireLe: Double? = null,
)

@Serializable
data class Reponse(
    val ok: Boolean = false,
    val message: String? = null,
    val statut: String? = null,
    val erreur: String? = null,
)
