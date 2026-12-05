package com.daoakashi.fluxlite

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.daoakashi.fluxlite.notif.Notifications
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.Etape
import com.daoakashi.fluxlite.ui.RacineFluxLite
import com.daoakashi.fluxlite.ui.lireLienAppairage
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android 15+ impose l'affichage bord à bord : barres système transparentes, l'interface gère les marges.
        super.onCreate(savedInstanceState)
        vm.verifierMaj(silencieux = true)  // nouvelle version sur le site ?
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        lireIntention(intent)

        // Captures d'écran et aperçu dans les applis récentes bloqués (réglable dans Compte).
        lifecycleScope.launch {
            vm.etat.collect { e ->
                if (e?.bloquerCaptures != false) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }

        setContent { RacineFluxLite(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lireIntention(intent)
    }

    override fun onResume() {
        super.onResume()
        if (vm.etape.value == Etape.PRINCIPAL) vm.demarrerVeille()
    }

    private fun lireIntention(i: Intent?) {
        i ?: return
        // QR code scanné avec l'appareil photo du téléphone : fluxlite://appairer?…
        i.data?.let { uri -> lireLienAppairage(uri.toString())?.let { vm.appairageRecu.value = it } }
        // Notification d'alerte touchée : ouvrir la caméra
        i.getStringExtra(Notifications.EXTRA_CAMERA)?.let { vm.cameraDemandee.value = it }
    }
}
