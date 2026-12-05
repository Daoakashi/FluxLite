package com.daoakashi.fluxlite.net

/**
 * Clé du serveur Flux : empreinte (160 bits, base32 de Crockford) de la clé publique de son certificat.
 * Le téléphone la retient à l'appairage puis refuse tout serveur qui ne présente pas exactement la même clé.
 * C'est ce qui rend la connexion sûre même avec un certificat auto-signé : pas d'autorité tierce, pas de
 * « petit curieux » possible au milieu (Wi-Fi public, box piratée, faux certificat).
 */
object CleServeur {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LONGUEUR = 32

    /** « fx7k-2m… » -> « FX7K2M… » ; tolère espaces, tirets, minuscules, O pour 0, I et L pour 1. */
    fun normaliser(texte: String): String = buildString {
        for (c in texte.uppercase()) {
            when {
                c.isWhitespace() || c == '-' || c == '_' || c == '.' -> Unit
                c == 'O' -> append('0')
                c == 'I' || c == 'L' -> append('1')
                c == 'U' -> append('V')
                else -> append(c)
            }
        }
    }

    fun estValide(cle: String) = cle.length == LONGUEUR && cle.all { it in ALPHABET }

    fun formater(cle: String) = cle.chunked(4).joinToString("-")

    fun base32(octets: ByteArray): String {
        val sortie = StringBuilder()
        var tampon = 0
        var bits = 0
        for (o in octets) {
            tampon = (tampon shl 8) or (o.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                sortie.append(ALPHABET[(tampon shr bits) and 31])
            }
            tampon = tampon and ((1 shl bits) - 1)
        }
        if (bits > 0) sortie.append(ALPHABET[(tampon shl (5 - bits)) and 31])
        return sortie.toString()
    }

    /** Clé depuis la clé publique (SubjectPublicKeyInfo DER), exactement ce que Flux hache de son côté. */
    fun depuisSpki(spki: ByteArray): String = base32(Sha256.hacher(spki).copyOf(20))

    /** Clé depuis le certificat complet (DER), pour les plateformes qui ne donnent que le certificat (iOS). */
    fun depuisCertificatDer(der: ByteArray): String? = Der.spki(der)?.let { depuisSpki(it) }

    /** Comparaison en temps constant. */
    fun egales(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var d = 0
        for (i in a.indices) d = d or (a[i].code xor b[i].code)
        return d == 0
    }
}

/** Lecture minimale du DER d'un certificat X.509 : on n'en extrait que la clé publique (SubjectPublicKeyInfo). */
internal object Der {
    /** (début du contenu, longueur du contenu, position après l'élément) de l'élément qui commence en `i`. */
    private fun element(d: ByteArray, i: Int): Triple<Int, Int, Int>? {
        if (i + 2 > d.size) return null
        var p = i + 1
        val premier = d[p++].toInt() and 0xFF
        val longueur: Int
        if (premier < 0x80) {
            longueur = premier
        } else {
            val n = premier and 0x7F
            if (n == 0 || n > 4 || p + n > d.size) return null
            var l = 0
            repeat(n) { l = (l shl 8) or (d[p++].toInt() and 0xFF) }
            longueur = l
        }
        if (longueur < 0 || p + longueur > d.size) return null
        return Triple(p, longueur, p + longueur)
    }

    fun spki(cert: ByteArray): ByteArray? {
        // Certificate ::= SEQUENCE { tbsCertificate SEQUENCE { [0] version?, serial, sigAlg, issuer, validity,
        //                                                        subject, subjectPublicKeyInfo, … }, … }
        val certificat = element(cert, 0) ?: return null
        if (cert[0].toInt() and 0xFF != 0x30) return null
        val tbs = element(cert, certificat.first) ?: return null
        if (cert[certificat.first].toInt() and 0xFF != 0x30) return null
        var i = tbs.first
        if (cert[i].toInt() and 0xFF == 0xA0) i = (element(cert, i) ?: return null).third   // version
        repeat(5) { i = (element(cert, i) ?: return null).third }   // serial, sigAlg, issuer, validity, subject
        if (cert[i].toInt() and 0xFF != 0x30) return null
        val spki = element(cert, i) ?: return null
        return cert.copyOfRange(i, spki.third)
    }
}

/** SHA-256 en Kotlin pur (FIPS 180-4) : le même calcul sur Android et iOS, testé contre l'implémentation Java. */
object Sha256 {
    private val K = intArrayOf(
        0x428a2f98, 0x71374491, -0x4a3f0431, -0x164a245b, 0x3956c25b, 0x59f111f1, -0x6dc07d5c, -0x54e3a12b,
        -0x27f85568, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, -0x7f214e02, -0x6423f959, -0x3e640e8c,
        -0x1b64963f, -0x1041b87a, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        -0x67c1aeae, -0x57ce3993, -0x4ffcd838, -0x40a68039, -0x391ff40d, -0x2a586eb9, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, -0x7e3d36d2, -0x6d8dd37b,
        -0x5d40175f, -0x57e599b5, -0x3db47490, -0x3893ae5d, -0x2e6d17e7, -0x2966f9dc, -0xbf1ca7b, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, -0x7b3787ec, -0x7338fdf8, -0x6f410006, -0x5baf9315, -0x41065c09, -0x398e870e,
    )

    fun hacher(donnees: ByteArray): ByteArray {
        val h = intArrayOf(0x6a09e667, -0x4498517b, 0x3c6ef372, -0x5ab00ac6, 0x510e527f, -0x64fa9774, 0x1f83d9ab, 0x5be0cd19)
        val bits = donnees.size.toLong() * 8
        val total = ((donnees.size + 9 + 63) / 64) * 64
        val m = ByteArray(total)
        donnees.copyInto(m)
        m[donnees.size] = 0x80.toByte()
        for (i in 0 until 8) m[total - 1 - i] = (bits ushr (8 * i)).toByte()
        val w = IntArray(64)
        for (bloc in 0 until total step 64) {
            for (t in 0 until 16) {
                val j = bloc + t * 4
                w[t] = ((m[j].toInt() and 0xFF) shl 24) or ((m[j + 1].toInt() and 0xFF) shl 16) or
                        ((m[j + 2].toInt() and 0xFF) shl 8) or (m[j + 3].toInt() and 0xFF)
            }
            for (t in 16 until 64) {
                val s0 = w[t - 15].rotateRight(7) xor w[t - 15].rotateRight(18) xor (w[t - 15] ushr 3)
                val s1 = w[t - 2].rotateRight(17) xor w[t - 2].rotateRight(19) xor (w[t - 2] ushr 10)
                w[t] = w[t - 16] + s0 + w[t - 7] + s1
            }
            var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]
            var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
            for (t in 0 until 64) {
                val t1 = hh + (e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)) + ((e and f) xor (e.inv() and g)) + K[t] + w[t]
                val t2 = (a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)) + ((a and b) xor (a and c) xor (b and c))
                hh = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh
        }
        val sortie = ByteArray(32)
        for (i in 0 until 8) for (j in 0 until 4) sortie[i * 4 + j] = (h[i] ushr (24 - 8 * j)).toByte()
        return sortie
    }
}
