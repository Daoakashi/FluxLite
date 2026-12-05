package com.daoakashi.fluxlite

/** Version de l'application et description de l'appareil, fournies par la plateforme au démarrage. */
object InfosAppli {
    data class Valeurs(
        val version: String,
        /** « Samsung Galaxy S24 · Android 15 », « iPad · iPadOS 18.2 » */
        val appareil: String,
        /** Site officiel : mises à jour (Android) et adresse du relais Internet. */
        val site: String = "https://daoakashi.github.io/flux-web",
        /** « android » ou « ios » */
        val plateforme: String,
    )

    private var v = Valeurs("?", "?", plateforme = "?")
    val version get() = v.version
    val appareil get() = v.appareil
    val site get() = v.site
    val plateforme get() = v.plateforme
    val estIos get() = v.plateforme == "ios"
    val systeme get() = com.daoakashi.fluxlite.systeme

    fun definir(valeurs: Valeurs) {
        v = valeurs
    }
}
