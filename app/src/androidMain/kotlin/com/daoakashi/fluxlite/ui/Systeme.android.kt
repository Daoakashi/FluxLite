package com.daoakashi.fluxlite.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.daoakashi.fluxlite.notif.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

fun Context.activite(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
actual fun RetourSysteme(actif: Boolean, action: () -> Unit) = BackHandler(enabled = actif, onBack = action)

@Composable
actual fun ModeImmersif(paysageForce: Boolean) {
    val contexte = LocalContext.current
    val vue = LocalView.current
    val activite = remember { contexte.activite() }
    DisposableEffect(Unit) {
        val fenetre = activite?.window
        val ctrl = fenetre?.let { WindowCompat.getInsetsController(it, vue) }
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        vue.keepScreenOn = true
        onDispose {
            ctrl?.show(WindowInsetsCompat.Type.systemBars())
            vue.keepScreenOn = false
            activite?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    LaunchedEffect(paysageForce) {
        activite?.requestedOrientation = if (paysageForce) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}

@Composable
actual fun rememberDemandeNotifications(apres: () -> Unit): () -> Unit {
    val contexte = LocalContext.current
    val demande = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { apres() }
    return {
        if (Build.VERSION.SDK_INT >= 33 && !Notifications.autorisees(contexte)) demande.launch(Manifest.permission.POST_NOTIFICATIONS)
        else apres()
    }
}
