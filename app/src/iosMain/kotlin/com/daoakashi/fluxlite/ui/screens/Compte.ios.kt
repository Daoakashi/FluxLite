package com.daoakashi.fluxlite.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import com.daoakashi.fluxlite.InfosAppli
import com.daoakashi.fluxlite.data.Etat
import com.daoakashi.fluxlite.net.Plateforme
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.theme.Flux
import kotlinx.coroutines.launch

@Composable
actual fun ReglagesAlertes(vm: AppViewModel, e: Etat) {
    val c = Flux.c
    LigneReglage(Ico.CLOCHE_SIMPLE, "Alertes quand FluxLite est ouvert",
        "iOS met les applis en pause en arrière-plan : gardez FluxLite ouvert pour être prévenu (les notifications " +
            "push arriveront dans une prochaine version).")
    LigneReglage(Ico.RECHARGER, "Réglages des notifications", "Réglages iOS › Notifications › FluxLite", onClick = {
        Plateforme.services.ouvrirLien("app-settings:")
    })
}

@Composable
actual fun LignesVersion(vm: AppViewModel) {
    LigneReglage(Ico.TELEPHONE, "FluxLite ${InfosAppli.version}", "Mises à jour par TestFlight")
}

@Composable
actual fun rememberExport(vm: AppViewModel): () -> Unit {
    val portee = rememberCoroutineScope()
    return {
        portee.launch {
            val json = vm.exporterDonnees() ?: return@launch
            Plateforme.services.partager("fluxlite-mes-donnees.json", json)
        }
    }
}
