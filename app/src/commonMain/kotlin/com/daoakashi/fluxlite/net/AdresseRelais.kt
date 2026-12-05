package com.daoakashi.fluxlite.net

/** Adresse d'un relais : hôte et port ; ws = relais du serveur Flux sur Cloudflare (joint en WebSocket). */
data class AdresseRelais(val hote: String, val port: Int, val ws: Boolean = false, val tls: Boolean = true) {
    override fun toString(): String {
        val h = if (':' in hote) "[$hote]" else hote
        if (ws) {
            val defaut = if (tls) 443 else 80
            return (if (tls) "wss://" else "ws://") + h + (if (port == defaut) "" else ":$port")
        }
        return if (port == PORT_DEFAUT) h else "$h:$port"
    }

    companion object {
        const val PORT_DEFAUT = 443
        /** Nom d'hôte de remplacement quand le PC Flux n'a pas d'adresse locale connue (appairé hors WiFi). */
        const val HOTE_INTERNET = "flux.relais.invalid"
        private val HOTE_VALIDE = Regex("[A-Za-z0-9.\\-:]+")

        /**
         * « relais.exemple.be », « relais.exemple.be:8443 », « [2001:db8::1]:443 » -> Adresse, ou null.
         * « wss://serveur.exemple.be » : relais du serveur Flux (Cloudflare), joint en WebSocket.
         * Même lecture que Relais.lire (Android).
         */
        fun lire(texte: String?): AdresseRelais? {
            var t = texte?.trim() ?: return null
            var ws = false
            var tls = true
            val bas = t.lowercase()
            if (bas.startsWith("wss://")) { ws = true; t = t.substring(6) }
            else if (bas.startsWith("ws://")) { ws = true; tls = false; t = t.substring(5) }
            for (prefixe in listOf("https://", "http://", "fluxrelais://")) {
                if (t.lowercase().startsWith(prefixe)) t = t.substring(prefixe.length)
            }
            val barre = t.indexOf('/')
            if (barre >= 0) t = t.substring(0, barre)
            t = t.trim()
            if (t.isEmpty()) return null
            val hote: String
            var port = ""
            if (t.startsWith("[")) {
                val fin = t.indexOf(']')
                if (fin < 0) return null
                hote = t.substring(1, fin)
                val reste = t.substring(fin + 1)
                if (reste.startsWith(":")) port = reste.substring(1)
            } else if (t.indexOf(':') >= 0 && t.indexOf(':') == t.lastIndexOf(':')) {
                hote = t.substring(0, t.indexOf(':'))
                port = t.substring(t.indexOf(':') + 1)
            } else {
                hote = t
            }
            val p = if (port.isEmpty()) (if (ws && !tls) 80 else PORT_DEFAUT) else port.toIntOrNull() ?: return null
            if (hote.isEmpty() || p <= 0 || p >= 65536 || !HOTE_VALIDE.matches(hote)) return null
            return AdresseRelais(hote, p, ws, tls)
        }
    }
}
