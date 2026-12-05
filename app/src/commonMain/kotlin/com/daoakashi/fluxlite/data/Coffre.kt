package com.daoakashi.fluxlite.data

/**
 * Chiffre le jeton de session avec une clé rangée dans le coffre du téléphone (Keystore Android, trousseau iOS) :
 * même une copie des fichiers de l'appli est inutilisable.
 */
expect object Coffre {
    fun chiffrer(texte: String): String
    fun dechiffrer(donnees: String): String?
}
