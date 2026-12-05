package com.daoakashi.fluxlite.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.daoakashi.fluxlite.InfosAppli
import com.daoakashi.fluxlite.data.Etat
import com.daoakashi.fluxlite.notif.Notifications
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.theme.Flux
import com.daoakashi.fluxlite.update.EtatMaj
import com.daoakashi.fluxlite.update.MiseAJour
import kotlinx.coroutines.launch

@SuppressLint("BatteryLife")
@Composable
actual fun ReglagesAlertes(vm: AppViewModel, e: Etat) {
    val c = Flux.c
    val contexte = LocalContext.current
    // Permissions et batterie relues à chaque retour sur l'écran
    var notifOk by remember { mutableStateOf(Notifications.autorisees(contexte)) }
    var batterieOk by remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            notifOk = Notifications.autorisees(contexte)
            batterieOk = contexte.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(contexte.packageName)
        }
    }
    val demandeNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifOk = it }
    if (!notifOk && Build.VERSION.SDK_INT >= 33) {
        LigneReglage(Ico.ATTENTION, "Autoriser les notifications", "Sans cela, aucune alerte ne s'affiche",
            couleur = c.attention, onClick = { demandeNotif.launch(Manifest.permission.POST_NOTIFICATIONS) })
    }
    LigneReglage(Ico.CLOCHE_SIMPLE, "Recevoir les alertes appli fermée",
        if (e.ecouteArrierePlan) "Une petite notification indique que FluxLite veille" else "Alertes seulement quand l'appli est ouverte") {
        Interrupteur(e.ecouteArrierePlan) { vm.ecouteArrierePlan(it) }
    }
    if (e.ecouteArrierePlan && !batterieOk) {
        LigneReglage(Ico.ATTENTION, "Ne pas limiter FluxLite en veille", "Recommandé : sinon Android peut retarder les alertes",
            couleur = c.attention, onClick = {
                runCatching {
                    contexte.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${contexte.packageName}")))
                }
            })
    }
    LigneReglage(Ico.RECHARGER, "Réglages des notifications Android", "Sons, vibrations, écran verrouillé", onClick = {
        contexte.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, contexte.packageName))
    })
}

private fun texteMaj(m: EtatMaj) = when (m) {
    EtatMaj.Rien -> "Toucher pour chercher une mise à jour"
    EtatMaj.Verification -> "Recherche en cours…"
    EtatMaj.AJour -> "À jour"
    is EtatMaj.Disponible -> "Nouvelle version ${m.v.versionName} disponible"
    is EtatMaj.Telechargement -> "Téléchargement de ${m.v.versionName}…" +
        if (m.progression >= 0) " ${(m.progression * 100).toInt()} %" else ""
    is EtatMaj.Installation -> "Installation de ${m.v.versionName}…"
    is EtatMaj.Erreur -> m.message
}

@Composable
actual fun LignesVersion(vm: AppViewModel) {
    val c = Flux.c
    val contexte = LocalContext.current
    val portee = rememberCoroutineScope()
    val maj by MiseAJour.etat.collectAsState()
    LigneReglage(Ico.TELEPHONE, "FluxLite ${InfosAppli.version}", texteMaj(maj),
        onClick = if (maj is EtatMaj.Telechargement || maj is EtatMaj.Installation) null else ({ vm.verifierMaj(false); Unit }))
    val m = maj
    if (m is EtatMaj.Disponible) {
        if (m.v.notes.isNotBlank()) Text(m.v.notes, style = MaterialTheme.typography.bodySmall, color = c.texte2,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
        Bouton("Installer la version ${m.v.versionName}", {
            if (!MiseAJour.peutInstaller(contexte)) {
                vm.messages.tryEmit("Autorisez FluxLite à installer des applications, puis revenez ici.")
                MiseAJour.ouvrirAutorisation(contexte)
            } else portee.launch { MiseAJour.telechargerEtInstaller(contexte.applicationContext, m.v) }
        }, Modifier.fillMaxWidth(), icone = Ico.TELECHARGER)
    }
    if (m is EtatMaj.Telechargement) {
        Spacer(Modifier.height(8.dp))
        if (m.progression >= 0) LinearProgressIndicator(progress = { m.progression }, modifier = Modifier.fillMaxWidth(),
            color = c.accent, trackColor = c.surface2)
        else LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent, trackColor = c.surface2)
    }
}

@Composable
actual fun rememberExport(vm: AppViewModel): () -> Unit {
    val contexte = LocalContext.current
    val portee = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) portee.launch {
            val json = vm.exporterDonnees() ?: return@launch
            runCatching { contexte.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } }
                .onSuccess { vm.messages.tryEmit("Vos données ont été exportées.") }
                .onFailure { vm.messages.tryEmit("Export impossible : ${it.message}") }
        }
    }
    return { export.launch("fluxlite-mes-donnees.json") }
}
