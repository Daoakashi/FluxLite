package com.daoakashi.fluxlite.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daoakashi.fluxlite.ui.icons.LogoVagues
import com.daoakashi.fluxlite.ui.screens.EcranAppairage
import com.daoakashi.fluxlite.ui.screens.EcranCgu
import com.daoakashi.fluxlite.ui.screens.EcranConnexion
import com.daoakashi.fluxlite.ui.screens.EcranPrincipal
import com.daoakashi.fluxlite.ui.theme.Flux
import com.daoakashi.fluxlite.ui.theme.ThemeFlux

/** Toute l'application : appairage, conditions, connexion, puis écran principal. Commune à Android et iOS. */
@Composable
fun RacineFluxLite(vm: AppViewModel) {
    ThemeFlux {
        val etape by vm.etape.collectAsState()
        val info by vm.info.collectAsState()
        val messages = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { vm.messages.collect { messages.showSnackbar(it) } }
        Box(Modifier.fillMaxSize().background(Flux.c.fond)) {
            AnimatedContent(etape, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "etape") { e ->
                when (e) {
                    Etape.CHARGEMENT -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LogoVagues(taille = 72.dp) }
                    Etape.APPAIRAGE -> EcranAppairage(vm)
                    Etape.CGU -> EcranCgu(info, { vm.accepterCgu() }, { vm.oublierServeur() })
                    Etape.CONNEXION -> EcranConnexion(vm)
                    Etape.PRINCIPAL -> EcranPrincipal(vm)
                }
            }
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 90.dp)) { d ->
                Snackbar(shape = RoundedCornerShape(16.dp), containerColor = Flux.c.surface2, contentColor = Flux.c.texte,
                    modifier = Modifier.padding(horizontal = 16.dp)) { Text(d.visuals.message) }
            }
        }
    }
}
