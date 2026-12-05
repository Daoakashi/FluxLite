package com.daoakashi.fluxlite

import com.daoakashi.fluxlite.alarme.LecteurSons
import com.daoakashi.fluxlite.data.Cloche
import com.daoakashi.fluxlite.net.Api
import com.daoakashi.fluxlite.net.ErreurApi
import com.daoakashi.fluxlite.net.Evenement
import com.daoakashi.fluxlite.net.Plateforme
import com.daoakashi.fluxlite.net.ReseauAndroid
import com.daoakashi.fluxlite.net.Serveur
import com.daoakashi.fluxlite.net.Services
import com.daoakashi.fluxlite.net.estCleIncorrecte
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * API commune + réseau Android contre un vrai serveur FluxLite de Flux (lancé à part) :
 *   FLUXLITE_ESSAI="port clé" ./gradlew :app:testDebugUnitTest
 * Sans la variable, le test ne fait rien.
 */
class ApiReelleTest {
    private object SansServices : Services {
        override fun ouvrirLien(url: String) {}
        override fun envoyerMail(adresse: String, sujet: String, corps: String) {}
        override fun partager(titre: String, texte: String) {}
        override fun scannerQr(fini: (String?) -> Unit, echec: () -> Unit) {}
        override suspend fun lireUrl(url: String): String? = null
        override fun demarrerVeille(arrierePlan: Boolean) {}
        override val arrierePlanPossible = false
        override fun arreterVeille() {}
        override val nouvelleVersion = MutableStateFlow<String?>(null)
        override val sons: LecteurSons get() = error("non utilisé")
        override fun notifierAlarme(titre: String?, texte: String) {}
        override fun notifierAlerte(e: Evenement, photo: ByteArray?, cloche: Cloche, regroupees: Int) {}
        override fun notifierMessage(titre: String, texte: String, id: Int) {}
    }

    @Test
    fun serveurReel() = runBlocking {
        val essai = System.getenv("FLUXLITE_ESSAI") ?: return@runBlocking
        val (port, cle) = essai.split(" ")
        Plateforme.installer(ReseauAndroid, SansServices, InfosAppli.Valeurs("test", "JVM", plateforme = "android"))
        val s = Serveur("127.0.0.1", port.toInt(), cle)

        val info = Api(s).info()
        assertEquals("0.14.1", info.versionFlux)
        println("info : ${info.nom} · Flux ${info.versionFlux}")

        // Mauvaise clé : refus clair, avant tout envoi
        try {
            Api(s.copy(cle = "0".repeat(32))).info()
            fail("clé incorrecte acceptée")
        } catch (e: Exception) {
            assertTrue(e.estCleIncorrecte(), "attendu : clé incorrecte, reçu $e")
        }

        // Appairage par la liste d'adresses du QR code (la première ne répond pas)
        val (srv, _) = Api.appairer(listOf("192.0.2.1", "127.0.0.1"), port.toInt(), cle)
        assertEquals("127.0.0.1", srv.hote)

        // Mauvais mot de passe : erreur de l'API avec son message
        try {
            Api(s).connexion("anne@x.be", "faux-mot-de-passe")
            fail("mot de passe faux accepté")
        } catch (e: ErreurApi) {
            assertEquals(401, e.code)
            println("refus : ${e.message}")
        }

        val r = Api(s).connexion("anne@x.be", "motdepasse123")
        val api = Api(s, r.jeton)
        assertEquals("anne@x.be", api.profil().mail)
        println("caméras : ${api.cameras().cameras.size}")
        println("journal : ${api.journal().journal.size} événement(s)")
        val depart = api.attente(null).dernier
        val t0 = System.currentTimeMillis()
        api.attente(depart, 1)
        assertTrue(System.currentTimeMillis() - t0 >= 900, "attente longue trop courte")
        // Serveur lancé sans la fenêtre de Flux : le pilotage répond par une erreur claire de l'API
        val pilotage = runCatching { api.pilotage() }.exceptionOrNull()
        assertTrue(pilotage is ErreurApi, "pilotage : $pilotage")
        println("pilotage : ${pilotage.message}")
        assertEquals(null, api.image("inconnue"))
        println("export : ${api.exporterDonnees().length} caractères")
        api.deconnexion()
        try {
            api.profil()
            fail("session encore valide après déconnexion")
        } catch (e: ErreurApi) {
            assertEquals(401, e.code)
        }
    }
}
