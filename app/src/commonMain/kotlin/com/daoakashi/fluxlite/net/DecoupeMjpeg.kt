package com.daoakashi.fluxlite.net

/**
 * Découpe la vidéo MJPEG du PC Flux (multipart « --fluxlite », en-têtes Content-Length et X-Personnes) en images,
 * à partir de morceaux reçus dans n'importe quel découpage.
 */
class DecoupeMjpeg {
    private var tampon = ByteArray(256 * 1024)
    private var taille = 0
    private var longueur = -1       // image en cours : octets attendus
    private var personnes = 0

    fun ajouter(morceau: ByteArray): List<ImageFlux> {
        if (taille + morceau.size > tampon.size) {
            if (taille + morceau.size > MAX) throw ErreurReseau("Vidéo illisible (image trop grande).")
            tampon = tampon.copyOf(maxOf(tampon.size * 2, taille + morceau.size))
        }
        morceau.copyInto(tampon, taille)
        taille += morceau.size
        val images = ArrayList<ImageFlux>(1)
        var debut = 0
        while (true) {
            if (longueur < 0) {
                // Chercher « --fluxlite » puis la fin des en-têtes (ligne vide)
                val marque = chercher(MARQUE, debut)
                if (marque < 0) {
                    debut = maxOf(debut, taille - MARQUE.size)   // garder une marque peut-être coupée
                    break
                }
                val finEntetes = chercher(FIN_ENTETES, marque)
                val finEntetesLf = chercher(FIN_ENTETES_LF, marque)
                val (fin, sep) = when {
                    finEntetes >= 0 && (finEntetesLf < 0 || finEntetes <= finEntetesLf) -> finEntetes to FIN_ENTETES.size
                    finEntetesLf >= 0 -> finEntetesLf to FIN_ENTETES_LF.size
                    else -> { debut = marque; break }
                }
                val entetes = tampon.copyOfRange(marque, fin).decodeToString()
                var l = -1
                var p = 0
                for (ligne in entetes.split('\n')) {
                    val i = ligne.indexOf(':')
                    if (i < 0) continue
                    val cle = ligne.substring(0, i).trim().lowercase()
                    val valeur = ligne.substring(i + 1).trim()
                    when (cle) {
                        "content-length" -> l = valeur.toIntOrNull() ?: -1
                        "x-personnes" -> p = valeur.toIntOrNull() ?: 0
                    }
                }
                if (l <= 0 || l > MAX) throw ErreurReseau("Vidéo illisible.")
                longueur = l
                personnes = p
                debut = fin + sep
            }
            if (taille - debut < longueur) break
            images.add(ImageFlux(tampon.copyOfRange(debut, debut + longueur), personnes))
            debut += longueur
            longueur = -1
        }
        if (debut > 0) {
            tampon.copyInto(tampon, 0, debut, taille)
            taille -= debut
        }
        return images
    }

    private fun chercher(motif: ByteArray, depuis: Int): Int {
        var i = maxOf(0, depuis)
        val dernier = taille - motif.size
        while (i <= dernier) {
            var j = 0
            while (j < motif.size && tampon[i + j] == motif[j]) j++
            if (j == motif.size) return i
            i++
        }
        return -1
    }

    private companion object {
        const val MAX = 20_000_000
        val MARQUE = "--fluxlite".encodeToByteArray()
        val FIN_ENTETES = "\r\n\r\n".encodeToByteArray()
        val FIN_ENTETES_LF = "\n\n".encodeToByteArray()
    }
}
