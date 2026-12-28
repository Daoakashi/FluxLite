package com.daoakashi.fluxlite.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.daoakashi.fluxlite.FluxLiteApp
import com.daoakashi.fluxlite.data.Affichage
import com.daoakashi.fluxlite.data.Etat
import com.daoakashi.fluxlite.data.ModeAlertes
import com.daoakashi.fluxlite.data.ServeurEnregistre
import com.daoakashi.fluxlite.data.idCamera
import com.daoakashi.fluxlite.net.Api
import com.daoakashi.fluxlite.net.Camera
import com.daoakashi.fluxlite.net.ApiCentral
import com.daoakashi.fluxlite.net.Droits
import com.daoakashi.fluxlite.net.MachineFlux
import com.daoakashi.fluxlite.net.MembresFlux
import com.daoakashi.fluxlite.net.MoiFlux
import com.daoakashi.fluxlite.net.ReponseFlux
import com.daoakashi.fluxlite.net.SessionFlux
import com.daoakashi.fluxlite.net.TotpFlux
import com.daoakashi.fluxlite.securite.CleAppareil
import com.daoakashi.fluxlite.net.CleServeur
import com.daoakashi.fluxlite.net.ErreurApi
import com.daoakashi.fluxlite.net.EtatArmement
import com.daoakashi.fluxlite.net.EtatPilotage
import com.daoakashi.fluxlite.net.Evenement
import com.daoakashi.fluxlite.net.ReponseExport
import com.daoakashi.fluxlite.net.InfoServeur
import com.daoakashi.fluxlite.net.PlageHoraire
import com.daoakashi.fluxlite.net.Profil
import com.daoakashi.fluxlite.net.Relais
import com.daoakashi.fluxlite.net.Serveur
import com.daoakashi.fluxlite.net.messageErreur
import com.daoakashi.fluxlite.notif.AlertService
import com.daoakashi.fluxlite.notif.Ecoute
import com.daoakashi.fluxlite.update.MiseAJour
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Version des conditions d'utilisation affichées dans l'application (identique côté serveur Flux). */
const val CGU_VERSION = "2026-12"

enum class Etape { CHARGEMENT, COMPTE, APPAIRAGE, CGU, CONNEXION, PRINCIPAL }

data class EtatCameras(
    val cameras: List<Camera> = emptyList(),
    val charge: Boolean = false,
    val erreur: String? = null,
    val sansEntreprise: Boolean = false,
    val detectionGlobale: Boolean = true,
    val pilotage: Boolean = false,
)

data class EtatPilotageUi(
    val etat: EtatPilotage? = null,
    val chargement: Boolean = false,
    val erreur: String? = null,
    val enCours: Set<String> = emptySet(),
)

data class EtatArmementUi(
    val etat: EtatArmement? = null,
    val chargement: Boolean = false,
    val erreur: String? = null,
    val envoi: Boolean = false,
    /** Heure de réception (ms) : le compte à rebours continue sur le téléphone entre deux lectures. */
    val recuA: Long = 0L,
)

data class EtatJournal(
    val evenements: List<Evenement> = emptyList(),
    val chargement: Boolean = false,
    val fin: Boolean = false,
    val erreur: String? = null,
    val filtreCamera: String? = null,
)

/** Compte Flux (FluxLite 2) : étape de l'écran d'accueil. */
data class EtatCompte(
    val etape: String = "connexion",        // connexion | inscription | verification | deux_facteurs | oubli | oubli_code
    val email: String = "",
    val motDePasse: String = "",
    val erreur: String? = null,
    val souvenir: Boolean = true,           // « Se souvenir de moi » : sinon la session s'arrête après 12 h
)

/** Entrée sur l'enregistreur courant (laissez-passer + défi). */
data class EtatEntree(val enCours: Boolean = false, val erreur: String? = null, val statut: String? = null)

/** Données d'appairage lues dans le QR code (ou le lien fluxlite://). relais : propre au PC Flux, souvent vide. */
data class Appairage(val hotes: List<String>, val port: Int, val cle: String, val nom: String, val relais: String = "")

fun lireLienAppairage(texte: String): Appairage? = try {
    val u = Uri.parse(texte.trim())
    if (u.scheme != "fluxlite" || u.host != "appairer") null else {
        val cle = CleServeur.normaliser(u.getQueryParameter("k").orEmpty())
        val hotes = u.getQueryParameter("h").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (!CleServeur.estValide(cle) || hotes.isEmpty()) null
        else Appairage(hotes, u.getQueryParameter("p")?.toIntOrNull() ?: 47810, cle, u.getQueryParameter("n") ?: "Flux",
            Relais.lire(u.getQueryParameter("r"))?.toString().orEmpty())
    }
} catch (_: Exception) {
    null
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FluxLiteApp
    private val reglages = app.reglages

    val etat: StateFlow<Etat?> = reglages.etat.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val etape: StateFlow<Etape> = reglages.etat.map { e ->
        when {
            e.compteJeton == null -> Etape.COMPTE
            e.serveur == null -> Etape.APPAIRAGE
            e.cguAcceptee != CGU_VERSION -> Etape.CGU
            e.jeton == null -> Etape.CONNEXION
            else -> Etape.PRINCIPAL
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Etape.CHARGEMENT)

    private val _info = MutableStateFlow<InfoServeur?>(null)
    val info = _info.asStateFlow()

    private val _profil = MutableStateFlow<Profil?>(null)
    val profil = _profil.asStateFlow()

    private val _cameras = MutableStateFlow(EtatCameras())
    val cameras = _cameras.asStateFlow()

    private val _journal = MutableStateFlow(EtatJournal())
    val journal = _journal.asStateFlow()

    /** Messages courts affichés en bas de l'écran. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Appairage reçu par un lien (QR code scanné avec l'appareil photo du téléphone). */
    val appairageRecu = MutableStateFlow<Appairage?>(null)

    /** Caméra à ouvrir en grand (notification touchée). */
    val cameraDemandee = MutableStateFlow<String?>(null)

    /** « direct » (même réseau que le PC Flux) ou « internet » (relais Flux). */
    val route: StateFlow<String> = app.route.asStateFlow()

    private val _occupe = MutableStateFlow(false)
    val occupe = _occupe.asStateFlow()

    private var ecouteLocale: Job? = null

    /** Profil du compte sur le serveur précédent : repris pour créer le compte sur un nouveau serveur. */
    private val _profilConnu = MutableStateFlow<Profil?>(null)
    val profilConnu = _profilConnu.asStateFlow()

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { purgerFichiers(false) }
        viewModelScope.launch {
            app.sessionPerdue.collect { m ->
                _profil.value = null
                messages.tryEmit(m)
            }
        }
        viewModelScope.launch {
            // Informations du serveur (nom, responsable RGPD…) dès qu'il est connu.
            reglages.etat.map { it.serveur }.collect { s -> if (s != null) chargerInfo(s) else _info.value = null }
        }
    }

    /** Captures d'écran interdites par le propriétaire d'un enregistreur suivi (le réglage du téléphone ne compte plus). */
    private val _capturesImposees = MutableStateFlow(false)
    val capturesImposees = _capturesImposees.asStateFlow()

    private suspend fun chargerInfo(s: Serveur) {
        try {
            val i = Api(s).info()
            _info.value = i
            if (i.capturesInterdites) _capturesImposees.value = true
            if (i.nom != s.nom) reglages.renommerServeur(i.nom)
            // Le PC Flux peut changer de relais : on suit (vide = relais du site).
            val relais = Relais.lire(i.relais)?.toString().orEmpty()
            if (i.fonctions.contains("relais") && relais != reglages.maintenant().relais) reglages.relais(relais)
        } catch (_: Exception) {
        }
    }

    private fun lancer(bloc: suspend () -> Unit) = viewModelScope.launch {
        _occupe.value = true
        try {
            bloc()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            gererErreur(e)
        } finally {
            _occupe.value = false
        }
    }

    /** Erreur à afficher DANS la fenêtre ouverte (le message du bas d'écran serait caché derrière elle). */
    val erreurDialogue = MutableStateFlow<String?>(null)

    private fun lancerDialogue(bloc: suspend () -> Unit) = viewModelScope.launch {
        _occupe.value = true
        erreurDialogue.value = null
        try {
            bloc()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            erreurDialogue.value = messageErreur(e)
        } finally {
            _occupe.value = false
        }
    }

    private suspend fun gererErreur(e: Exception) {
        if (e is ErreurApi && e.code == 401 && etape.value == Etape.PRINCIPAL) {
            reglages.enregistrerJeton(null)
            _profil.value = null
        }
        messages.tryEmit(messageErreur(e))
    }

    // --- appairage ------------------------------------------------------------------------
    fun appairer(hotes: List<String>, port: Int, cleSaisie: String, relais: String = "", surSucces: () -> Unit = {}) {
        val cle = CleServeur.normaliser(cleSaisie)
        if (!CleServeur.estValide(cle)) {
            messages.tryEmit("Clé invalide : 32 caractères, comme affiché dans Flux (page FluxLite).")
            return
        }
        // relais du lien : seulement pour CE PC (et seulement chiffré, voir Relais.lire)
        if (relais.isNotBlank()) Relais.definirPropre(cle, relais)
        if (hotes.isEmpty() && Relais.actif(cle) == null) {
            messages.tryEmit("Indiquez l'adresse du PC Flux (aucun relais Internet connu pour l'instant).")
            return
        }
        lancer {
            val (serveur, info) = Api.appairer(hotes, port, cle)
            reglages.enregistrerServeur(serveur, (listOf(serveur.hote) + hotes).filter { it.isNotBlank() }.distinct())
            reglages.relais(Relais.lire(info.relais)?.toString() ?: relais)
            _info.value = info
            val par = if (Relais.route(cle) == "internet") " par Internet" else ""
            messages.tryEmit("Connecté à « ${info.nom} »$par. Clé vérifiée.")
            surSucces()
        }
    }

    fun oublierServeur() = lancer {
        runCatching { app.api()?.deconnexion() }
        AlertService.arreter(getApplication())
        reglages.oublierServeur()
        _profil.value = null
        _cameras.value = EtatCameras()
        _journal.value = EtatJournal()
    }

    fun accepterCgu() = lancer {
        reglages.accepterCgu(CGU_VERSION)

    }

    // --- compte Flux (FluxLite 2 : serveur Flux) -----------------------------------------------------
    private val _compte = MutableStateFlow(EtatCompte())
    val compte = _compte.asStateFlow()

    private val _moi = MutableStateFlow<MoiFlux?>(null)
    val moi = _moi.asStateFlow()

    fun etapeCompte(etape: String, email: String = _compte.value.email) {
        _compte.value = EtatCompte(etape = etape, email = email)
    }

    private fun erreurCompte(e: Exception) {
        _compte.value = _compte.value.copy(erreur = messageErreur(e))
    }

    private suspend fun sessionOuverte(r: SessionFlux, email: String) {
        val j = r.jeton ?: throw ErreurApi(500, "Réponse incomplète du serveur Flux.")
        reglages.enregistrerCompte(j, email)
        _compte.value = EtatCompte()
        chargerMoi()
    }

    fun creerCompte(email: String, motDePasse: String, prenom: String, nom: String) = lancer {
        try {
            val r = app.central(false).inscription(email.trim().lowercase(), motDePasse, prenom.trim(), nom.trim(), CGU_VERSION)
            _compte.value = EtatCompte("verification", email.trim().lowercase(), motDePasse)
            messages.tryEmit(r.message ?: "Code envoyé.")
        } catch (e: Exception) { erreurCompte(e) }
    }

    fun verifierCode(code: String) = lancer {
        val c = _compte.value
        try {
            sessionOuverte(app.central(false).verifier(c.email, code.trim(), c.motDePasse, CleAppareil.publique(getApplication())), c.email)
            messages.tryEmit("Compte confirmé. Bienvenue !")
        } catch (e: Exception) { erreurCompte(e) }
    }

    fun renvoyerCode() = lancer {
        try {
            messages.tryEmit(app.central(false).renvoyerCode(_compte.value.email).message ?: "Nouveau code envoyé.")
        } catch (e: Exception) { erreurCompte(e) }
    }

    /** Connexion au compte ; code : appli d'authentification ou code de secours (étape « deux_facteurs »). */
    fun connexionCompte(email: String, motDePasse: String, code: String? = null, souvenir: Boolean = true) = lancer {
        val adresse = email.trim().lowercase()
        try {
            val r = app.central(false).connexion(adresse, motDePasse, CleAppareil.publique(getApplication()), code?.trim(), souvenir)
            if (r.etape == "deux_facteurs") {
                _compte.value = EtatCompte("deux_facteurs", adresse, motDePasse, souvenir = souvenir)
                return@lancer
            }
            sessionOuverte(r, adresse)
        } catch (e: ErreurApi) {
            if (e.statut == "a_verifier") _compte.value = EtatCompte("verification", adresse, motDePasse, e.message)
            else erreurCompte(e)
        } catch (e: Exception) { erreurCompte(e) }
    }

    fun motDePasseOublie(email: String) = lancer {
        try {
            val r = app.central(false).motDePasseOublie(email.trim().lowercase())
            _compte.value = EtatCompte("oubli_code", email.trim().lowercase())
            messages.tryEmit(r.message ?: "Code envoyé.")
        } catch (e: Exception) { erreurCompte(e) }
    }

    fun validerOubli(code: String, nouveau: String) = lancer {
        val c = _compte.value
        try {
            val r = app.central(false).motDePasseOublieValider(c.email, code.trim(), nouveau)
            _compte.value = EtatCompte("connexion", c.email)
            messages.tryEmit(r.message ?: "Mot de passe changé.")
        } catch (e: Exception) { erreurCompte(e) }
    }

    fun chargerMoi() = viewModelScope.launch {
        try {
            val m = app.central().moi()
            _moi.value = m
            app.idsMachines = m.machines.associate { it.cle to it.id }
            synchroniserEnregistreurs(m)
        } catch (e: ErreurApi) {
            if (e.code == 401 && reglages.maintenant().compteJeton != null) {
                reglages.oublierCompte(); _moi.value = null; messages.tryEmit("Votre session Flux a expiré : reconnectez-vous.")
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Les enregistreurs du compte deviennent les serveurs suivis, sans QR code ni appairage : une invitation acceptée
     * (ou un nouveau téléphone) fait apparaître le PC tout seul. Le serveur Flux est la racine de confiance : il donne
     * la clé du PC (épinglée) ; hors du WiFi du magasin, la connexion passe par le relais. Un accès retiré disparaît.
     */
    private suspend fun synchroniserEnregistreurs(m: MoiFlux) {
        val e = reglages.maintenant()
        if (e.ajoutDepuis != null) return  // appairage manuel en cours : on n'y touche pas
        val connus = buildSet { e.serveur?.cle?.let { add(it) }; e.autres.forEach { add(it.serveur.cle) } }
        val nouveaux = m.machines.filter { it.statut == "active" && it.cle !in connus }
        for (mc in nouveaux) {
            val s = Serveur(mc.adresses.firstOrNull().orEmpty(), mc.port ?: 47810, mc.cle, mc.nom.ifBlank { "Flux" })
            if (reglages.maintenant().serveur == null) reglages.enregistrerServeur(s, mc.adresses)
            else reglages.ajouterAutre(ServeurEnregistre(s, mc.adresses, affiche = true))
        }
        // accès retiré (ou enregistreur quitté) : il ne reste pas dans la liste
        val cles = m.machines.map { it.cle }.toSet()
        for (a in e.autres) if (a.serveur.cle !in cles) reglages.retirerAutre(a.serveur.cle)
        if (nouveaux.isEmpty()) return
        messages.tryEmit(if (nouveaux.size == 1) "« ${nouveaux[0].nom} » ajouté à vos enregistreurs."
                         else "${nouveaux.size} enregistreurs ajoutés.")
        // sessions ouvertes en arrière-plan, puis les caméras s'affichent
        viewModelScope.launch {
            for (mc in nouveaux) runCatching { if (reglages.maintenant().serveur?.cle != mc.cle) app.ouvrirSession(mc.cle) }
            runCatching { rafraichirCameras() }
        }
    }

    /** Déconnexion du compte Flux : toutes les sessions sur les PC sont fermées sur ce téléphone. */
    fun deconnexionCompte() = lancer {
        runCatching { app.central().deconnexion() }
        purgerFichiers(true)
        AlertService.arreter(getApplication())
        reglages.oublierCompte()
        _moi.value = null
        _profil.value = null
        _cameras.value = EtatCameras()
        _journal.value = EtatJournal()
    }

    fun changerMotDePasseCompte(ancien: String, nouveau: String, fini: () -> Unit) = lancerDialogue {
        val r = app.central().changerMotDePasse(ancien, nouveau)
        messages.tryEmit(r.message ?: "Mot de passe changé.")
        fini()
    }

    /** Clé de l'appli d'authentification en cours d'ajout : gardée ici pour survivre au passage dans l'autre appli. */
    val totpEnCours = MutableStateFlow<TotpFlux?>(null)

    fun preparerTotp() = lancer { totpEnCours.value = app.central().preparerTotp() }

    /** Codes de secours à montrer une seule fois. */
    val codesSecours = MutableStateFlow<List<String>?>(null)

    fun activerTotp(code: String, motDePasse: String, fini: () -> Unit) = lancerDialogue {
        val r = app.central().activerTotp(code.trim(), motDePasse)
        totpEnCours.value = null
        codesSecours.value = r.codesSecours
        messages.tryEmit(r.message ?: "Double authentification activée.")
        fini()
        chargerMoi()
    }

    fun desactiverTotp(code: String, motDePasse: String, fini: () -> Unit) = lancerDialogue {
        val r = app.central().desactiverTotp(code.trim(), motDePasse)
        messages.tryEmit(r.message ?: "Double authentification retirée.")
        fini()
        chargerMoi()
    }

    // --- enregistreurs : ouvrir, entrer, prendre possession ------------------------------------------
    private val _entree = MutableStateFlow(EtatEntree())
    val entree = _entree.asStateFlow()

    /** Ouvre un enregistreur de la liste du compte : appairage (clé vérifiée) si besoin, puis entrée. */
    fun ouvrirMachine(m: MachineFlux) = lancer {
        val e = reglages.maintenant()
        when {
            e.serveur?.cle == m.cle -> {}
            e.autres.any { it.serveur.cle == m.cle } -> basculer(m.cle)
            else -> {
                if (e.serveur != null) reglages.commencerAjout()
                val (serveur, info) = Api.appairer(m.adresses, m.port ?: 47810, m.cle)
                reglages.enregistrerServeur(serveur, (listOf(serveur.hote) + m.adresses).filter { it.isNotBlank() }.distinct())
                reglages.relais(Relais.lire(info.relais)?.toString().orEmpty())
                _info.value = info
            }
        }
        if (reglages.maintenant().jeton == null) entrer() else { chargerProfil(); redemarrerVeille() }
    }

    /** Entrée sur l'enregistreur courant : laissez-passer du serveur Flux + défi signé par la clé de l'appareil. */
    fun entrer(): kotlinx.coroutines.Job = viewModelScope.launch {
        val cle = reglages.maintenant().serveur?.cle ?: return@launch
        if (_entree.value.enCours) return@launch
        _entree.value = EtatEntree(enCours = true)
        try {
            app.ouvrirSession(cle)
            reglages.terminerAjout()
            _entree.value = EtatEntree()
            chargerProfil()
            resetDernier()
            redemarrerVeille()
        } catch (e: Exception) {
            _entree.value = EtatEntree(erreur = messageErreur(e), statut = (e as? ErreurApi)?.statut)
        }
    }

    /** Le propriétaire saisit le code affiché sur le PC Flux : il en devient le détenteur. */
    fun prendrePossession(code: String): kotlinx.coroutines.Job = lancer {
        val cle = reglages.maintenant().serveur?.cle ?: return@lancer
        try {
            val r = app.central().prise(cle, code.trim())
            messages.tryEmit(r.message ?: "Vous êtes le détenteur de cet enregistreur.")
            app.idsMachines = emptyMap()
            chargerMoi().join()
            entrer()
        } catch (e: Exception) {
            _entree.value = EtatEntree(erreur = messageErreur(e), statut = (e as? ErreurApi)?.statut ?: "non_membre")
        }
    }

    fun repondreInvitation(id: Int, accepter: Boolean) = lancer {
        app.central().repondre(id, accepter)
        messages.tryEmit(if (accepter) "Invitation acceptée : l'enregistreur s'ajoute à vos caméras." else "Invitation refusée.")
        app.idsMachines = emptyMap()
        chargerMoi()
    }

    // --- gestion des accès (détenteur et administrateurs) ---------------------------------------------
    private val _acces = MutableStateFlow<MembresFlux?>(null)
    val acces = _acces.asStateFlow()

    fun chargerAcces(machine: Int) = lancer { _acces.value = app.central().membres(machine) }

    private fun gerer(machine: Int, bloc: suspend (ApiCentral) -> ReponseFlux) = lancer {
        val r = bloc(app.central())
        r.message?.let { messages.tryEmit(it) }
        _acces.value = app.central().membres(machine)
    }

    fun inviter(machine: Int, email: String, role: String, droits: Droits) = gerer(machine) { it.inviter(machine, email.trim().lowercase(), role, droits) }
    fun modifierMembre(machine: Int, membre: Int, role: String, droits: Droits) = gerer(machine) { it.modifier(machine, membre, role, droits) }
    fun retirerMembre(machine: Int, membre: Int) = gerer(machine) { it.retirer(machine, membre) }
    fun annulerInvitation(machine: Int, inv: Int) = gerer(machine) { it.annulerInvitation(machine, inv) }
    fun transfererPropriete(machine: Int, membre: Int, motDePasse: String) = gerer(machine) { it.transferer(machine, membre, motDePasse) }

    /** Alertes de cet enregistreur par mail (envoyées par le serveur Flux, sans photo). */
    fun mailAlertes(machine: MachineFlux, actif: Boolean) = lancer {
        val r = app.central().mailAlertes(machine.id, actif)
        messages.tryEmit(r.message ?: if (actif) "Alertes par mail activées." else "Alertes par mail coupées.")
        chargerMoi()
    }

    fun quitterMachine(machine: MachineFlux) = lancer {
        val r = app.central().quitter(machine.id)
        messages.tryEmit(r.message ?: "Vous n'avez plus accès à cet enregistreur.")
        retirerServeurSync(machine.cle)
        chargerMoi()
    }

    private suspend fun resetDernier() {
        app.api()?.let { api -> runCatching { reglages.dernierEvenement(api.attente(null).dernier) } }
    }

    fun deconnexion() = lancer {
        runCatching { app.api()?.deconnexion() }
        AlertService.arreter(getApplication())
        reglages.enregistrerJeton(null)
        _profil.value = null
        _cameras.value = EtatCameras()
        _journal.value = EtatJournal()
        // D'autres serveurs suivis ont encore une session : le premier devient le serveur courant
        reglages.maintenant().autres.firstOrNull { it.jeton != null }?.let { basculer(it.serveur.cle) }
    }

    // --- plusieurs PC Flux --------------------------------------------------------------------------
    /** Ajouter un PC Flux : le serveur courant est mis de côté (avec sa session) le temps de l'appairage. */
    fun ajouterServeur() = lancer {
        _profilConnu.value = _profil.value ?: _profilConnu.value
        reglages.commencerAjout()
        _profil.value = null
        _info.value = null
    }

    fun annulerAjout() = lancer {
        reglages.annulerAjout()
        chargerProfil()
        redemarrerVeille()
    }

    /** Le serveur `cle` devient le serveur courant (compte, pilotage par défaut). */
    fun basculerVers(cle: String) = lancer { basculer(cle) }

    private suspend fun basculer(cle: String) {
        _profilConnu.value = _profil.value ?: _profilConnu.value
        reglages.basculerVers(cle)
        _profil.value = null
        _pilotageSrv.value = ""
        _armement.value = EtatArmementUi()
        chargerProfil()
        rafraichirCameras()
        redemarrerVeille()
    }

    fun retirerServeur(cle: String) = lancer { retirerServeurSync(cle) }

    private suspend fun retirerServeurSync(cle: String) {
        val e = reglages.maintenant()
        if (e.serveur?.cle == cle) {
            runCatching { app.api()?.deconnexion() }
            reglages.oublierServeur()
            _profil.value = null
            chargerProfil()
        } else {
            e.autres.firstOrNull { it.serveur.cle == cle }?.let { a ->
                runCatching { if (a.jeton != null) Api(a.serveur, a.jeton).deconnexion() }
            }
            reglages.retirerAutre(cle)
        }
        rafraichirCameras()
        redemarrerVeille()
    }

    fun afficherServeur(cle: String, affiche: Boolean) = viewModelScope.launch {
        reglages.afficherServeur(cle, affiche)
        rafraichirCameras()
        redemarrerVeille()
    }

    /** Une autre session est refusée par son serveur (expirée, compte suspendu) : on l'oublie et on prévient. */
    private suspend fun sessionAutrePerdue(a: ServeurEnregistre) {
        reglages.majAutre(a.serveur.cle) { it.copy(jeton = null) }
        // FluxLite 2 : un nouveau laissez-passer suffit, sans rien demander à l'utilisateur
        if (runCatching { app.ouvrirSession(a.serveur.cle) }.isFailure)
            messages.tryEmit("${a.serveur.nom} : accès momentanément impossible (réessai automatique).")
    }

    private fun redemarrerVeille() = viewModelScope.launch {
        AlertService.arreter(getApplication())
        ecouteLocale?.cancel()
        ecouteLocale = null
        demarrerVeille()
    }

    fun chargerProfil() = viewModelScope.launch {
        try {
            app.api()?.let { _profil.value = it.profil() }
        } catch (e: Exception) {
            if (e is ErreurApi) gererErreur(e)
        }
    }

    // --- caméras -----------------------------------------------------------------------------
    /** Rafraîchit la liste toutes les 3 s tant que l'écran des caméras est visible. */
    suspend fun boucleCameras() {
        while (kotlin.coroutines.coroutineContext.isActive) {
            rafraichirCameras()
            delay(3_000)
        }
    }

    /** Caméras de tous les PC Flux affichés, repérées par « clé du serveur|identifiant ». */
    /** Dernier essai d'ouverture de session par serveur (pour ne pas réessayer en boucle un PC éteint). */
    private val essaisSession = java.util.concurrent.ConcurrentHashMap<String, Long>()

    suspend fun rafraichirCameras() = kotlinx.coroutines.coroutineScope {
        val e0 = reglages.maintenant()
        // serveurs suivis sans session (ajoutés par le compte, ou session perdue) : une tentative par minute au plus
        val maintenant = System.currentTimeMillis()
        for (a in e0.autres.filter { it.jeton == null && it.affiche }) {
            if (maintenant - (essaisSession[a.serveur.cle] ?: 0L) < 60_000) continue
            essaisSession[a.serveur.cle] = maintenant
            launch { runCatching { app.ouvrirSession(a.serveur.cle) } }
        }
        val e = reglages.maintenant()
        val courant = e.serveur
        val autres = e.autres.filter { it.jeton != null && it.affiche }
        val plusieurs = e.serveursAffiches > 1
        val api = app.api()
        data class Lot(val cameras: List<Camera> = emptyList(), val erreur: String? = null, val entreprise: Boolean = true,
                       val detection: Boolean = true, val pilotage: Boolean = false)
        // tous les serveurs en même temps, chacun avec son délai : un PC éteint ne retarde plus les autres
        val lotCourant = if (api != null && courant != null && (e.courantAffiche || autres.isEmpty())) async {
            try {
                val r = kotlinx.coroutines.withTimeout(10_000) { api.cameras() }
                Lot(r.cameras.map { it.copy(id = idCamera(courant.cle, it.id), serveur = if (plusieurs) courant.nom else "") },
                    null, r.entreprise, r.detection, r.pilotage)
            } catch (ex: kotlinx.coroutines.TimeoutCancellationException) {
                Lot(erreur = "${courant.nom} : ne répond pas.")
            } catch (ex: kotlinx.coroutines.CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (ex is ErreurApi && ex.code == 401) gererErreur(ex)
                Lot(erreur = messageErreur(ex))
            }
        } else null
        val lotsAutres = autres.map { a ->
            async {
                try {
                    val r = kotlinx.coroutines.withTimeout(10_000) { Api(a.serveur, a.jeton).cameras() }
                    Lot(r.cameras.map { it.copy(id = idCamera(a.serveur.cle, it.id), serveur = if (plusieurs) a.serveur.nom else "") },
                        pilotage = r.pilotage)
                } catch (ex: kotlinx.coroutines.TimeoutCancellationException) {
                    Lot(erreur = "${a.serveur.nom} : ne répond pas.")
                } catch (ex: kotlinx.coroutines.CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    if (ex is ErreurApi && ex.code == 401) sessionAutrePerdue(a)
                    Lot(erreur = "${a.serveur.nom} : ${messageErreur(ex)}")
                }
            }
        }
        val c = lotCourant?.await()
        val o = lotsAutres.map { it.await() }
        val liste = (listOfNotNull(c) + o).flatMap { it.cameras }
        val erreur = c?.erreur ?: o.firstNotNullOfOrNull { it.erreur }
        val pilotage = (c?.pilotage ?: false) || o.any { it.pilotage }
        _cameras.value = if (liste.isEmpty() && erreur != null) _cameras.value.copy(charge = true, erreur = erreur)
        else EtatCameras(liste, true, if (liste.isEmpty()) null else erreur, c != null && !c.entreprise && liste.isEmpty(),
            c?.detection ?: true, pilotage)
    }

    suspend fun apiCourante(): Api? = app.api()

    /** Client du serveur d'une caméra (« clé|id ») et l'identifiant à lui envoyer. */
    suspend fun apiPour(idCamera: String): Pair<Api, String>? = app.apiPour(idCamera)

    /** Client d'un PC Flux suivi (vide = serveur courant). */
    suspend fun apiDe(cle: String): Api? = app.apiDe(cle)

    // --- export encadré (Flux 0.16.3, avis juridique du 28/12/2026) --------------------------------------
    /** Le détenteur exporte toujours ; un administrateur seulement si le détenteur lui a donné le droit. */
    fun peutExporter(srv: String): Boolean {
        val cle = srv.ifBlank { etat.value?.serveur?.cle.orEmpty() }
        val m = _moi.value?.machines?.firstOrNull { it.cle == cle } ?: return false
        return m.role == "detenteur" || (m.role == "admin" && m.droits.exporter)
    }

    /** Exporte : le PC gèle l'original et inscrit l'export au registre ; le téléphone garde la copie filigranée 7 jours
     *  dans son stockage privé (jamais la galerie). Rien n'est téléchargé pour une « preuve » : elle reste sur le PC. */
    fun exporter(e: Evenement, motif: String, reference: String, destinataire: String,
                 fini: (ReponseExport, java.io.File?) -> Unit) = lancerDialogue {
        val api = app.apiDe(e.srv) ?: throw IllegalStateException("Ce PC Flux n'est pas connecté.")
        val r = try {
            api.exporter(e.id, motif, reference.trim(), destinataire.trim())
        } catch (x: com.daoakashi.fluxlite.net.ErreurApi) {
            if (x.statut == "deux_facteurs_requis") throw IllegalStateException(
                "Exporter demande la double authentification : activez-la dans Compte › Sécurité du compte Flux, " +
                    "puis reconnectez-vous au PC Flux.")
            throw x
        }
        val fichier = if (r.partagePermis) {
            val dossier = java.io.File(getApplication<android.app.Application>().filesDir, "exports")
            api.telechargerExport(r.id, java.io.File(dossier,
                "flux_export_${e.srv.filter { it.isLetterOrDigit() }.take(8)}_${r.id}.${if (r.type == "video") "mp4" else "jpg"}"))
        } else null
        fini(r, fichier)
    }

    /** Exports de plus de 7 jours et vidéos en cache de plus de 24 h ; tout, à la déconnexion. */
    fun purgerFichiers(tout: Boolean) {
        val ctx = getApplication<android.app.Application>()
        val t = System.currentTimeMillis()
        listOf(java.io.File(ctx.filesDir, "exports") to 7L * 86_400_000, java.io.File(ctx.cacheDir, "clips") to 86_400_000L)
            .forEach { (dossier, age) ->
                dossier.listFiles()?.forEach { f -> if (tout || t - f.lastModified() > age) f.delete() }
            }
    }

    /** Suppression du compte Flux (droit à l'effacement) ; le téléphone oublie tout ensuite. */
    fun supprimerCompte(motDePasse: String, code: String?, fini: () -> Unit) = lancerDialogue {
        val r = app.central().supprimerCompte(motDePasse, code)
        purgerFichiers(true)
        runCatching { AlertService.arreter(getApplication()) }
        reglages.oublierCompte()
        _moi.value = null
        _profil.value = null
        _cameras.value = EtatCameras()
        _journal.value = EtatJournal()
        messages.tryEmit(r.message ?: "Compte supprimé.")
        fini()
    }

    fun masquer(cameraId: String, masquee: Boolean) = viewModelScope.launch { reglages.masquer(cameraId, masquee) }
    fun basculerMuette(cameraId: String) = viewModelScope.launch { reglages.basculerMuette(cameraId) }
    fun affichage(a: Affichage) = viewModelScope.launch { reglages.affichage(a) }

    /** Relit les informations du serveur courant (plugins installés depuis, nouvelles fonctions…). */
    fun rechargerInfo() = viewModelScope.launch { reglages.maintenant().serveur?.let { chargerInfo(it) } }

    // --- armement (plugin « Clavier d'armement » de Flux) -----------------------------------------
    private val _armement = MutableStateFlow(EtatArmementUi())
    val armement = _armement.asStateFlow()

    /** Lit l'état des secteurs sur le PC Flux (appelée toutes les 2 s tant que l'écran Alarme est ouvert). */
    suspend fun lireArmement() {
        val api = app.api() ?: return
        if (_armement.value.etat == null) _armement.value = _armement.value.copy(chargement = true)
        try {
            val etat = api.armement()
            val recu = System.currentTimeMillis()
            _armement.value = _armement.value.copy(etat = etat, chargement = false, erreur = null, recuA = recu)
            com.daoakashi.fluxlite.alarme.SonsAlarme.mettreAJour(getApplication(), etat, recu)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is ErreurApi && e.code == 401) gererErreur(e)
            _armement.value = _armement.value.copy(chargement = false, erreur = when {
                e is ErreurApi && e.code == 404 -> "Le plugin « Clavier d'armement » n'est pas activé sur ce PC Flux."
                else -> messageErreur(e)
            })
        }
    }

    /** Armer / désarmer avec le code personnel (le même que sur le clavier de Flux). Renvoie vrai si accepté. */
    fun actionArmement(action: String, code: String, secteurs: List<String>, fini: (Boolean) -> Unit) = viewModelScope.launch {
        val api = app.api() ?: return@launch
        _armement.value = _armement.value.copy(envoi = true)
        try {
            val r = api.armer(action, code, secteurs)
            val recu = System.currentTimeMillis()
            _armement.value = EtatArmementUi(r, recuA = recu)
            com.daoakashi.fluxlite.alarme.SonsAlarme.mettreAJour(getApplication(), r, recu)
            r.message?.let { messages.tryEmit(it) }
            fini(true)
        } catch (e: Exception) {
            if (e is ErreurApi && e.code == 401) gererErreur(e) else messages.tryEmit(messageErreur(e))
            _armement.value = _armement.value.copy(envoi = false)
            fini(false)
        }
    }

    // --- pilotage à distance de Flux ---------------------------------------------------------------
    private val _pilotage = MutableStateFlow(EtatPilotageUi())
    val pilotage = _pilotage.asStateFlow()

    /** Serveur piloté dans la feuille de pilotage (vide = serveur courant). */
    private val _pilotageSrv = MutableStateFlow("")
    val pilotageSrv = _pilotageSrv.asStateFlow()

    /** Envoyer aussi les réglages généraux aux autres serveurs suivis. */
    val piloterTous = MutableStateFlow(false)

    fun choisirPilotage(cle: String) {
        _pilotageSrv.value = cle
        _pilotage.value = EtatPilotageUi()
        chargerPilotage()
    }

    private suspend fun clePilotage(): String = _pilotageSrv.value.ifEmpty { reglages.maintenant().serveur?.cle.orEmpty() }

    fun chargerPilotage() = viewModelScope.launch {
        val api = app.apiDe(_pilotageSrv.value) ?: return@launch
        _pilotage.value = _pilotage.value.copy(chargement = true, erreur = null)
        try {
            _pilotage.value = EtatPilotageUi(api.pilotage())
        } catch (e: Exception) {
            if (e is ErreurApi && e.code == 401) gererErreur(e)
            _pilotage.value = _pilotage.value.copy(chargement = false,
                erreur = if (e is ErreurApi && e.code == 404) "Ce PC Flux est trop ancien : mettez Flux à jour (0.9 ou plus)."
                else messageErreur(e))
        }
    }

    /** Change un réglage de Flux à distance. L'interrupteur bouge tout de suite ; il revient en arrière si Flux refuse. */
    fun piloter(cle: String, valeur: Boolean, cameraId: String? = null) = viewModelScope.launch {
        val srvPilote = clePilotage()
        // Commande de caméra : envoyée au serveur de la caméra. Réglage général : au serveur choisi dans la feuille.
        val (api, idBrut) = if (cameraId != null) app.apiPour(cameraId) ?: return@launch
        else (app.apiDe(_pilotageSrv.value) ?: return@launch) to null
        val surCeServeur = api.serveur.cle == srvPilote
        val id = cameraId ?: cle
        val avant = _pilotage.value
        if (surCeServeur) _pilotage.value = avant.copy(enCours = avant.enCours + id, etat = avant.etat?.let { e ->
            when {
                cameraId != null -> e.copy(cameras = e.cameras.map { if (it.id == idBrut) it.copy(detection = valeur) else it })
                cle == "detection.actif" -> e.copy(detection = valeur)
                else -> e.copy(canaux = e.canaux.map { if (it.cle == cle) it.copy(actif = valeur) else it })
            }
        })
        try {
            val e = api.piloter(cle, valeur, idBrut)
            if (surCeServeur) _pilotage.value = EtatPilotageUi(e, enCours = _pilotage.value.enCours - id)
            if (cameraId == null && piloterTous.value) {
                val etat = reglages.maintenant()
                val autres = (listOfNotNull(etat.serveur?.cle) + etat.autres.filter { it.jeton != null }.map { it.serveur.cle })
                    .filter { it != api.serveur.cle }
                var refus = 0
                for (c in autres) runCatching { app.apiDe(c)?.piloter(cle, valeur, null) }.onFailure { refus++ }
                messages.tryEmit(if (refus == 0) "Réglage envoyé à ${autres.size + 1} serveurs."
                else "$refus serveur(s) n'ont pas accepté le réglage (droit de pilotage ?).")
            }
            rafraichirCameras()
        } catch (e: Exception) {
            if (e is ErreurApi && e.code == 401 && api.serveur.cle == reglages.maintenant().serveur?.cle) gererErreur(e)
            if (surCeServeur) _pilotage.value = avant.copy(enCours = avant.enCours - id)
            messages.tryEmit(messageErreur(e))
        }
    }

    /** Plage horaire de la détection, sur le serveur choisi (et les autres si « appliquer aussi » est coché). */
    fun piloterHoraire(h: PlageHoraire) = viewModelScope.launch {
        val api = app.apiDe(_pilotageSrv.value) ?: return@launch
        val avant = _pilotage.value
        _pilotage.value = avant.copy(enCours = avant.enCours + "horaire", etat = avant.etat?.copy(horaire = h))
        try {
            val e = api.piloterHoraire(h)
            _pilotage.value = EtatPilotageUi(e, enCours = _pilotage.value.enCours - "horaire")
            if (piloterTous.value) {
                val etat = reglages.maintenant()
                val autres = (listOfNotNull(etat.serveur?.cle) + etat.autres.filter { it.jeton != null }.map { it.serveur.cle })
                    .filter { it != api.serveur.cle }
                var refus = 0
                for (c in autres) runCatching { app.apiDe(c)?.piloterHoraire(h) }.onFailure { refus++ }
                messages.tryEmit(if (refus == 0) "Plage horaire envoyée à ${autres.size + 1} serveurs."
                else "$refus serveur(s) n'ont pas accepté la plage horaire (Flux 0.10.1 ou droit de pilotage ?).")
            } else {
                messages.tryEmit(if (h.actif) "Plage horaire enregistrée." else "Plage horaire désactivée.")
            }
        } catch (e: Exception) {
            if (e is ErreurApi && e.code == 401 && api.serveur.cle == reglages.maintenant().serveur?.cle) gererErreur(e)
            _pilotage.value = avant.copy(enCours = avant.enCours - "horaire")
            messages.tryEmit(messageErreur(e))
        }
    }

    // --- cloche ----------------------------------------------------------------------------------
    fun modeAlertes(m: ModeAlertes) = viewModelScope.launch { reglages.modeAlertes(m) }
    fun delai(minutes: Int) = viewModelScope.launch { reglages.delai(minutes) }
    fun pause(heures: Int) = viewModelScope.launch {
        reglages.pause(if (heures <= 0) 0L else System.currentTimeMillis() + heures * 3_600_000L)
    }

    // --- journal ---------------------------------------------------------------------------------
    /** Plus ancien identifiant chargé par serveur (null : tout est chargé), pour « charger la suite ». */
    private val plusAnciens = HashMap<String, Long?>()

    /** Journal de tous les PC Flux affichés (ou du serveur de la caméra choisie), le plus récent en haut. */
    fun chargerJournal(reinitialiser: Boolean = true, camera: String? = _journal.value.filtreCamera) = viewModelScope.launch {
        if (!reinitialiser && (_journal.value.fin || _journal.value.chargement)) return@launch
        val e = reglages.maintenant()
        val courant = e.serveur ?: return@launch
        val cleCamera = camera?.takeIf { '|' in it }?.substringBefore('|')
        val cibles = buildList {
            if (e.jeton != null && (cleCamera == courant.cle || (cleCamera == null && e.courantAffiche))) add(courant)
            e.autres.filter { it.jeton != null && (cleCamera == it.serveur.cle || (cleCamera == null && it.affiche)) }
                .forEach { add(it.serveur) }
            if (isEmpty() && cleCamera == null && e.jeton != null) add(courant)
        }
        if (cibles.isEmpty()) return@launch
        _journal.value = _journal.value.copy(chargement = true, filtreCamera = camera, erreur = null,
            evenements = if (reinitialiser && camera != _journal.value.filtreCamera) emptyList() else _journal.value.evenements)
        if (reinitialiser) plusAnciens.clear()
        val idBrut = camera?.substringAfter('|')
        val plusieurs = e.serveursAffiches > 1
        val nouveaux = mutableListOf<Evenement>()
        var erreur: String? = null
        for (s in cibles) {
            if (!reinitialiser && plusAnciens.containsKey(s.cle) && plusAnciens[s.cle] == null) continue
            try {
                val api = app.apiDe(s.cle) ?: continue
                val r = api.journal(if (reinitialiser) null else plusAnciens[s.cle], idBrut)
                plusAnciens[s.cle] = if (r.journal.size < 40) null else r.journal.last().id
                nouveaux += r.journal.map { it.copy(srv = s.cle, serveur = if (plusieurs) s.nom else "",
                    cameraId = idCamera(s.cle, it.cameraId)) }
            } catch (ex: kotlinx.coroutines.CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (ex is ErreurApi && ex.code == 401 && s.cle == courant.cle) gererErreur(ex)
                plusAnciens[s.cle] = null
                erreur = messageErreur(ex)
            }
        }
        nouveaux.sortByDescending { it.heure }
        val liste = if (reinitialiser) nouveaux else _journal.value.evenements + nouveaux
        _journal.value = EtatJournal(liste, false, plusAnciens.values.all { it == null },
            if (liste.isEmpty()) erreur else null, camera)
    }

    // --- veille des alertes ---------------------------------------------------------------------
    /** Appelée quand l'appli est au premier plan et connectée : démarre la veille (service ou écoute locale). */
    fun demarrerVeille() = viewModelScope.launch {
        val e = reglages.maintenant()
        if (e.jeton == null && e.autres.none { it.jeton != null }) return@launch
        if (e.ecouteArrierePlan) {
            ecouteLocale?.cancel()
            AlertService.demarrer(getApplication())
        } else if (ecouteLocale?.isActive != true) {
            ecouteLocale = viewModelScope.launch {
                Ecoute(getApplication()) { if (_journal.value.evenements.isNotEmpty()) chargerJournal() }.boucle()
            }
        }
    }

    fun ecouteArrierePlan(actif: Boolean) = viewModelScope.launch {
        reglages.ecoute(actif)
        if (!actif) AlertService.arreter(getApplication())
        demarrerVeille()
    }

    fun bloquerCaptures(actif: Boolean) = viewModelScope.launch { reglages.bloquerCaptures(actif) }

    // --- mises à jour -------------------------------------------------------------------------------
    fun verifierMaj(silencieux: Boolean) = viewModelScope.launch {
        // Vérification discrète une fois par lancement de l'application (un petit fichier sur le site).
        if (silencieux && MiseAJour.etat.value != com.daoakashi.fluxlite.update.EtatMaj.Rien) return@launch
        reglages.majVerifiee(System.currentTimeMillis())
        MiseAJour.verifier(silencieux)
    }
}
