package com.daoakashi.fluxlite.data

import com.daoakashi.fluxlite.ios.FluxLiteIos

/** Clé AES gardée dans le trousseau iOS (accessible seulement quand l'iPhone a été déverrouillé). */
actual object Coffre {
    actual fun chiffrer(texte: String): String = FluxLiteIos.natif.chiffrer(texte)
    actual fun dechiffrer(donnees: String): String? = FluxLiteIos.natif.dechiffrer(donnees)
}
