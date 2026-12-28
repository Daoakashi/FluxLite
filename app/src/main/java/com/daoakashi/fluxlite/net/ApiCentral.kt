package com.daoakashi.fluxlite.net

import android.os.Build
import com.daoakashi.fluxlite.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Serveur Flux (Flux Central) : comptes FluxLite, enregistreurs, invitations, laissez-passer.
 * Connexion HTTPS classique (certificat public) ; aucune image ne passe par ici.
 */
class ApiCentral(private val base: String, private val jeton: String? = null) {

    @Serializable
    private data class Erreur(val erreur: String? = null, val code: String? = null)

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val client by lazy {
            OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(25, TimeUnit.SECONDS).build()
        }
    }

    private fun requete(chemin: String) = Request.Builder().url(base.trimEnd('/') + "/api/app" + chemin).apply {
        header("User-Agent", "FluxLite/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})")
        if (jeton != null) header("Authorization", "Bearer $jeton")
    }

    private suspend inline fun <reified T> appel(methode: String, chemin: String, corps: JsonObject? = null): T =
        withContext(Dispatchers.IO) {
            val b = when {
                corps != null -> corps.toString().toRequestBody(JSON)
                methode == "GET" || methode == "DELETE" -> null
                else -> "{}".toRequestBody(JSON)
            }
            client.newCall(requete(chemin).method(methode, b).build()).execute().use { r ->
                val texte = r.body?.string().orEmpty()
                if (!r.isSuccessful) {
                    val e = runCatching { JsonFlux.decodeFromString<Erreur>(texte) }.getOrNull()
                    throw ErreurApi(r.code, e?.erreur ?: "Serveur Flux : erreur ${r.code}", e?.code)
                }
                JsonFlux.decodeFromString<T>(texte.ifBlank { "{}" })
            }
        }

    // --- compte -------------------------------------------------------------------------------------
    suspend fun inscription(email: String, motDePasse: String, prenom: String, nom: String, cgu: String): ReponseFlux =
        appel("POST", "/inscription", buildJsonObject {
            put("email", email); put("mot_de_passe", motDePasse); put("prenom", prenom); put("nom", nom); put("cgu_version", cgu)
            put("version_app", BuildConfig.VERSION_NAME)
        })

    suspend fun renvoyerCode(email: String): ReponseFlux = appel("POST", "/code", buildJsonObject { put("email", email) })

    suspend fun verifier(email: String, code: String, motDePasse: String, cleAppareil: String): SessionFlux =
        appel("POST", "/verifier", buildJsonObject {
            put("email", email); put("code", code); put("mot_de_passe", motDePasse); put("cle_appareil", cleAppareil)
            put("appareil", appareilCourant())
            put("version_app", BuildConfig.VERSION_NAME)
        })

    suspend fun connexion(email: String, motDePasse: String, cleAppareil: String, code: String? = null,
                          souvenir: Boolean = true): SessionFlux =
        appel("POST", "/connexion", buildJsonObject {
            put("email", email); put("mot_de_passe", motDePasse); put("cle_appareil", cleAppareil); put("souvenir", souvenir)
            put("appareil", appareilCourant()); put("version_app", BuildConfig.VERSION_NAME)
            code?.let { put("code", it) }
        })

    suspend fun deconnexion(): ReponseFlux = appel("POST", "/deconnexion")

    suspend fun motDePasseOublie(email: String): ReponseFlux =
        appel("POST", "/mot_de_passe_oublie", buildJsonObject { put("email", email) })

    suspend fun motDePasseOublieValider(email: String, code: String, nouveau: String): ReponseFlux =
        appel("POST", "/mot_de_passe_oublie/valider", buildJsonObject { put("email", email); put("code", code); put("nouveau", nouveau) })

    suspend fun changerMotDePasse(ancien: String, nouveau: String): ReponseFlux =
        appel("POST", "/mot_de_passe", buildJsonObject { put("ancien", ancien); put("nouveau", nouveau) })

    suspend fun preparerTotp(): TotpFlux = appel("POST", "/totp/preparer")

    suspend fun activerTotp(code: String, motDePasse: String): ReponseFlux =
        appel("POST", "/totp/activer", buildJsonObject { put("code", code); put("mot_de_passe", motDePasse) })

    suspend fun desactiverTotp(code: String, motDePasse: String): ReponseFlux =
        appel("POST", "/totp/desactiver", buildJsonObject { put("code", code); put("mot_de_passe", motDePasse) })

    suspend fun moi(): MoiFlux = appel("GET", "/moi")

    /** Supprime le compte Flux (RGPD art. 17). Refusé tant qu'on est détenteur d'un enregistreur. */
    suspend fun supprimerCompte(motDePasse: String, code: String?): ReponseFlux =
        appel("POST", "/compte/supprimer", buildJsonObject {
            put("mot_de_passe", motDePasse); code?.takeIf { it.isNotBlank() }?.let { put("code", it) }
        })

    // --- enregistreurs ------------------------------------------------------------------------------
    suspend fun prise(cle: String, code: String): PriseFlux =
        appel("POST", "/prise", buildJsonObject { put("cle", cle); put("code", code) })

    suspend fun laissezPasser(machine: Int): LaissezPasser = appel("POST", "/machines/$machine/laissez_passer")

    suspend fun repondre(invitation: Int, accepter: Boolean): ReponseFlux =
        appel("POST", "/invitations/$invitation/${if (accepter) "accepter" else "refuser"}")

    suspend fun membres(machine: Int): MembresFlux = appel("GET", "/machines/$machine/membres")

    suspend fun inviter(machine: Int, email: String, role: String, droits: Droits): ReponseFlux =
        appel("POST", "/machines/$machine/inviter", buildJsonObject {
            put("email", email); put("role", role); put("droits", JsonFlux.encodeToJsonElement(Droits.serializer(), droits))
        })

    suspend fun modifier(machine: Int, membre: Int, role: String, droits: Droits): ReponseFlux =
        appel("PATCH", "/machines/$machine/membres/$membre", buildJsonObject {
            put("role", role); put("droits", JsonFlux.encodeToJsonElement(Droits.serializer(), droits))
        })

    suspend fun retirer(machine: Int, membre: Int): ReponseFlux = appel("DELETE", "/machines/$machine/membres/$membre")

    suspend fun annulerInvitation(machine: Int, invitation: Int): ReponseFlux =
        appel("DELETE", "/machines/$machine/invitations/$invitation")

    suspend fun transferer(machine: Int, membre: Int, motDePasse: String): ReponseFlux =
        appel("POST", "/machines/$machine/membres/$membre/transferer", buildJsonObject { put("mot_de_passe", motDePasse) })

    suspend fun quitter(machine: Int): ReponseFlux = appel("POST", "/machines/$machine/quitter")
    suspend fun mailAlertes(machine: Int, actif: Boolean): ReponseFlux =
        appel("POST", "/machines/$machine/mail_alertes", buildJsonObject { put("actif", actif) })
}
