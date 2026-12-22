package com.daoakashi.fluxlite.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.daoakashi.fluxlite.BuildConfig
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.icons.LogoVagues
import com.daoakashi.fluxlite.ui.theme.Flux
import com.daoakashi.fluxlite.update.EtatMaj
import com.daoakashi.fluxlite.update.MiseAJour
import kotlinx.coroutines.launch

/** Version publiée « obligatoire » : l'appli est bloquée jusqu'à la mise à jour (anciennes versions obsolètes). */
@Composable
fun MiseAJourObligatoire(etat: EtatMaj) {
    val c = Flux.c
    val contexte = LocalContext.current
    val portee = rememberCoroutineScope()
    val v = when (etat) {
        is EtatMaj.Disponible -> etat.v
        is EtatMaj.Telechargement -> etat.v
        is EtatMaj.Installation -> etat.v
        else -> return
    }
    Box(Modifier.fillMaxSize().background(c.fond), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(28.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            LogoVagues(taille = 64.dp)
            Text("Mise à jour obligatoire", style = MaterialTheme.typography.headlineSmall, color = c.texte)
            Text("FluxLite ${v.versionName} remplace votre version (${BuildConfig.VERSION_NAME}), qui ne peut plus se " +
                "connecter aux enregistreurs Flux. Installez-la pour continuer.", style = MaterialTheme.typography.bodyMedium,
                color = c.texte2)
            if (v.notes.isNotBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall, color = c.texte3)
            when (etat) {
                is EtatMaj.Telechargement -> Text("Téléchargement… ${(etat.progression * 100).toInt()} %", color = c.texte)
                is EtatMaj.Installation -> Text("Installation…", color = c.texte)
                else -> Bouton("Mettre à jour", {
                    if (!MiseAJour.peutInstaller(contexte)) MiseAJour.ouvrirAutorisation(contexte)
                    else portee.launch { MiseAJour.telechargerEtInstaller(contexte, v) }
                }, Modifier.fillMaxWidth(), icone = Ico.TELECHARGER)
            }
        }
    }
}
