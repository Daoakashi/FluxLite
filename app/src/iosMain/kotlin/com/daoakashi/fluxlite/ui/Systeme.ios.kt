package com.daoakashi.fluxlite.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import platform.UIKit.UIApplication

@Composable
actual fun RetourSysteme(actif: Boolean, action: () -> Unit) {
    // iOS : pas de bouton retour système ; chaque écran a son bouton de fermeture.
}

@Composable
actual fun ModeImmersif(paysageForce: Boolean) {
    // Écran toujours allumé pendant la vidéo. (L'orientation suit l'iPhone / l'iPad : pas de rotation forcée sur iOS.)
    DisposableEffect(Unit) {
        UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}

@Composable
actual fun rememberDemandeNotifications(apres: () -> Unit): () -> Unit = {
    com.daoakashi.fluxlite.ios.FluxLiteIos.natif.demanderNotifications { apres() }
}
