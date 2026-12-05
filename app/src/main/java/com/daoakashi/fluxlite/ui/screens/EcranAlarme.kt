package com.daoakashi.fluxlite.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daoakashi.fluxlite.alarme.SonsAlarme
import com.daoakashi.fluxlite.net.SecteurArmement
import androidx.compose.ui.platform.LocalContext
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.icons.Icone
import com.daoakashi.fluxlite.ui.theme.Flux
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Couleur et icône d'un état de secteur (mêmes états que le clavier d'armement de Flux). */
@Composable
private fun couleurEtat(etat: String): Color = when (etat) {
    "arme" -> Flux.c.danger
    "sortie", "entree" -> Flux.c.attention
    "alarme" -> Color(0xFFFF2D55)
    else -> Flux.c.succes
}

private fun iconeEtat(etat: String) = when (etat) {
    "arme" -> Ico.ALARME
    "sortie" -> Ico.PORTE
    "entree" -> Ico.HORLOGE
    "alarme" -> Ico.SIRENE
    else -> Ico.CADENAS_OUVERT
}

/**
 * Écran « Alarme » : état des secteurs du plugin « Clavier d'armement » de Flux et clavier à code.
 * Tout est configuré sur le PC Flux (secteurs, caméras, codes, délais) : le téléphone affiche et commande.
 */
@Composable
fun EcranAlarme(vm: AppViewModel, basDePage: Dp) {
    val c = Flux.c
    val ea by vm.armement.collectAsState()
    val info by vm.info.collectAsState()
    var choix by rememberSaveable { mutableStateOf(setOf<String>()) }
    var clavier by rememberSaveable { mutableStateOf<String?>(null) }   // "armer" | "desarmer" | null
    var maintenant by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Lecture de l'état toutes les 2 s (le PC Flux reste la seule référence) + horloge locale pour les délais
    LaunchedEffect(Unit) {
        while (true) {
            vm.lireArmement()
            delay(2000)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            maintenant = System.currentTimeMillis()
            delay(250)
        }
    }
    val ecoule = ((maintenant - ea.recuA) / 1000).toInt().coerceAtLeast(0)
    val secteurs = ea.etat?.secteurs.orEmpty()
    val restant: (SecteurArmement) -> Int = { s -> (s.reste - ecoule).coerceAtLeast(0) }
    // Les secteurs choisis qui n'existent plus sont oubliés
    LaunchedEffect(secteurs.map { it.id }) { choix = choix.filter { id -> secteurs.any { it.id == id } }.toSet() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = basDePage + 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(Modifier.padding(start = 6.dp, bottom = 6.dp)) {
                    Text("Alarme", style = MaterialTheme.typography.headlineMedium, color = c.texte)
                    Text(info?.nom ?: "Flux", style = MaterialTheme.typography.bodyMedium, color = c.texte2)
                }
            }
            item { Resume(secteurs, restant, ea.etat?.bloque ?: 0) }
            item { ReglageSons() }
            if (ea.erreur != null && ea.etat == null) {
                item { MessageVide(Ico.ALARME, "Alarme indisponible", ea.erreur.orEmpty()) }
            } else if (ea.etat != null && secteurs.isEmpty()) {
                item {
                    MessageVide(Ico.ALARME, "Aucun secteur", "Créez les secteurs sur le PC Flux : Plugins › Clavier d'armement › " +
                            "Secteurs. Seuls les secteurs de vos caméras autorisées apparaissent ici.")
                }
            } else {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("SECTEURS", color = c.texte3, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Text(if (choix.isEmpty()) "Touchez pour choisir · sinon tous" else "${choix.size} choisi(s) · tout effacer",
                            color = if (choix.isEmpty()) c.texte3 else c.accentVif, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = choix.isNotEmpty()) { choix = emptySet() }
                                .padding(4.dp))
                    }
                }
                items(secteurs, key = { it.id }) { s ->
                    CarteSecteur(s, restant(s), s.id in choix) {
                        choix = if (s.id in choix) choix - s.id else choix + s.id
                    }
                }
                if (ea.erreur != null) item {
                    Text(ea.erreur.orEmpty(), color = c.attention, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
        }

        // Boutons d'action, au-dessus du dock
        if (secteurs.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 16.dp, end = 16.dp, bottom = basDePage + 2.dp - navigation()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GrosBouton("Armer", Ico.ALARME, c.danger, Modifier.weight(1f)) { clavier = "armer" }
                GrosBouton("Désarmer", Ico.CADENAS_OUVERT, c.succes, Modifier.weight(1f)) { clavier = "desarmer" }
            }
        }

        AnimatedVisibility(clavier != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(
                remember { MutableInteractionSource() }, null) { if (!ea.envoi) clavier = null })
        }
        AnimatedVisibility(clavier != null, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val action = clavier ?: "armer"
            val cibles = secteurs.filter { choix.isEmpty() || it.id in choix }
            ClavierCode(
                action = action,
                cibles = if (choix.isEmpty()) "Tous les secteurs autorisés pour votre code" else cibles.joinToString(", ") { it.nom },
                bloque = (ea.etat?.bloque ?: 0) - ecoule,
                envoi = ea.envoi,
                fermer = { clavier = null },
                valider = { code, fini ->
                    vm.actionArmement(action, code, choix.toList()) { ok ->
                        fini(ok)
                        if (ok) { clavier = null; choix = emptySet() }
                    }
                },
            )
        }
    }
}

@Composable
private fun navigation(): Dp = with(androidx.compose.ui.platform.LocalDensity.current) {
    WindowInsets.navigationBars.getBottom(this).toDp()
}

/** Bandeau du haut : état général (désarmé / armé / délai / alarme). */
@Composable
private fun Resume(secteurs: List<SecteurArmement>, restant: (SecteurArmement) -> Int, bloque: Int) {
    val c = Flux.c
    val alarme = secteurs.filter { it.etat == "alarme" }
    val delai = secteurs.filter { it.etat == "sortie" || it.etat == "entree" }
    val armes = secteurs.count { it.etat == "arme" }
    val etat = when {
        alarme.isNotEmpty() -> "alarme"
        delai.isNotEmpty() -> delai.first().etat
        armes > 0 -> "arme"
        else -> "desarme"
    }
    val couleur by animateColorAsState(couleurEtat(etat), label = "etat")
    val (titre, detail) = when (etat) {
        "alarme" -> "ALARME" to alarme.joinToString(" · ") { s -> s.nom + (s.origine.takeIf { it.isNotBlank() }?.let { " — $it" } ?: "") }
        "sortie" -> "Sortie : ${restant(delai.first())} s" to "Quittez les lieux. ${delai.joinToString(", ") { it.nom }}"
        "entree" -> "Entrée : ${restant(delai.first())} s" to "Tapez votre code pour désarmer ${delai.joinToString(", ") { it.nom }}"
        "arme" -> (if (armes == secteurs.size) "Tout est armé" else "Armé partiellement") to "$armes secteur(s) sur ${secteurs.size}"
        else -> (if (secteurs.isEmpty()) "Alarme" else "Désarmé") to (if (secteurs.isEmpty()) "Chargement…" else "${secteurs.size} secteur(s) au repos")
    }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val halo by pulse.animateFloat(1f, if (etat == "alarme" || etat == "entree") 1.25f else 1.08f,
        infiniteRepeatable(tween(if (etat == "alarme") 450 else 1400), RepeatMode.Reverse), label = "halo")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(couleur.copy(alpha = if (etat == "alarme") 0.22f else 0.12f))
            .border(1.dp, couleur.copy(alpha = 0.45f), RoundedCornerShape(26.dp)).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(64.dp).scale(halo).clip(CircleShape).background(couleur.copy(alpha = 0.18f)))
            val d = delai.firstOrNull()
            if (d != null && d.total > 0) {
                val p by animateFloatAsState(restant(d) / d.total.toFloat(), tween(250), label = "delai")
                Anneau(p, couleur, Modifier.size(64.dp))
            }
            Box(Modifier.size(50.dp).clip(CircleShape).background(couleur), contentAlignment = Alignment.Center) {
                Icone(iconeEtat(etat), taille = 28.dp, couleur = Color.White, epaisseur = 2f)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(titre, style = MaterialTheme.typography.titleLarge, color = c.texte, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = c.texte2, maxLines = 3)
            if (bloque > 0) {
                Spacer(Modifier.height(6.dp))
                Text("Clavier bloqué ($bloque s) après trop de codes faux", color = c.attention,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun Anneau(progres: Float, couleur: Color, modifier: Modifier) {
    Canvas(modifier) {
        val e = 4.dp.toPx()
        drawArc(couleur.copy(alpha = 0.25f), 0f, 360f, false, Offset(e / 2, e / 2), Size(size.width - e, size.height - e), style = Stroke(e))
        drawArc(couleur, -90f, 360f * progres.coerceIn(0f, 1f), false, Offset(e / 2, e / 2), Size(size.width - e, size.height - e),
            style = Stroke(e, cap = StrokeCap.Round))
    }
}

@Composable
private fun CarteSecteur(s: SecteurArmement, reste: Int, choisi: Boolean, surClic: () -> Unit) {
    val c = Flux.c
    val couleur = couleurEtat(s.etat)
    val bord by animateColorAsState(if (choisi) c.accent else c.trait.copy(alpha = 0.7f), label = "bord")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (choisi) c.accentDoux else c.surface)
            .border(if (choisi) 2.dp else 1.dp, bord, RoundedCornerShape(22.dp)).clickable(onClick = surClic).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(couleur.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icone(iconeEtat(s.etat), taille = 24.dp, couleur = couleur)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(s.nom, style = MaterialTheme.typography.titleMedium, color = c.texte, maxLines = 1)
                Text(
                    when (s.etat) {
                        "sortie" -> "Sortie en cours · $reste s"
                        "entree" -> "Entrée : code attendu · $reste s"
                        else -> s.libelle.ifBlank { s.etat }
                    },
                    style = MaterialTheme.typography.bodyMedium, color = couleur, fontWeight = FontWeight.SemiBold,
                )
            }
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(if (choisi) c.accent else Color.Transparent)
                    .border(1.5.dp, if (choisi) c.accent else c.texte3, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (choisi) Icone(Ico.VERIF, taille = 16.dp, couleur = Color.White, epaisseur = 2.4f) }
        }
        if ((s.etat == "sortie" || s.etat == "entree") && s.total > 0) {
            Spacer(Modifier.height(12.dp))
            val p by animateFloatAsState(reste / s.total.toFloat(), tween(250), label = "barre")
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(couleur.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(couleur))
            }
        }
        if (s.etat == "alarme" && s.origine.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text("Déclenchée : ${s.origine}", color = c.texte2, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Etiquette(if (s.mode == "intrusion") Ico.SIRENE else Ico.CLOCHE_SIMPLE, if (s.mode == "intrusion") "Intrusion" else "Alertes")
            if (s.cameras.isNotEmpty()) Etiquette(Ico.CAMERAS, "${s.cameras.size} caméra${if (s.cameras.size > 1) "s" else ""}")
            if (s.contacts > 0) Etiquette(Ico.CONTACT, "${s.contacts} contact${if (s.contacts > 1) "s" else ""}")
        }
    }
}

@Composable
private fun Etiquette(ico: Ico, texte: String) {
    val c = Flux.c
    Row(Modifier.clip(RoundedCornerShape(50)).background(c.surface2).padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icone(ico, taille = 14.dp, couleur = c.texte2)
        Spacer(Modifier.width(5.dp))
        Text(texte, color = c.texte2, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun GrosBouton(texte: String, ico: Ico, couleur: Color, modifier: Modifier, surClic: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val appuye by source.collectIsPressedAsState()
    val echelle by animateFloatAsState(if (appuye) 0.96f else 1f, label = "appui")
    Row(
        modifier.scale(echelle).height(58.dp).clip(RoundedCornerShape(20.dp)).background(couleur)
            .clickable(source, null, onClick = surClic),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icone(ico, taille = 22.dp, couleur = Color.White, epaisseur = 2f)
        Spacer(Modifier.width(10.dp))
        Text(texte, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** Clavier à code (4 à 8 chiffres), comme le clavier d'armement de Flux. */
@Composable
private fun ClavierCode(action: String, cibles: String, bloque: Int, envoi: Boolean, fermer: () -> Unit,
                        valider: (String, (Boolean) -> Unit) -> Unit) {
    val c = Flux.c
    val retour = LocalHapticFeedback.current
    val portee = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    val secousse = remember { Animatable(0f) }
    val couleur = if (action == "armer") c.danger else c.succes
    val envoyer = {
        if (code.length >= 4 && !envoi && bloque <= 0) {
            val tape = code
            valider(tape) { ok ->
                if (!ok) {
                    code = ""
                    retour.performHapticFeedback(HapticFeedbackType.LongPress)
                    portee.launch {
                        for (x in listOf(18f, -16f, 12f, -8f, 4f, 0f)) secousse.animateTo(x, tween(45))
                    }
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(c.panneau)
            .border(1.dp, c.trait, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
            .clickable(remember { MutableInteractionSource() }, null) {}
            .windowInsetsPadding(WindowInsets.navigationBars).padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.trait))
        Spacer(Modifier.height(16.dp))
        Box(Modifier.size(54.dp).clip(CircleShape).background(couleur.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icone(if (action == "armer") Ico.ALARME else Ico.CADENAS_OUVERT, taille = 28.dp, couleur = couleur)
        }
        Spacer(Modifier.height(10.dp))
        Text(if (action == "armer") "Armer" else "Désarmer", style = MaterialTheme.typography.titleLarge, color = c.texte)
        Text(cibles, style = MaterialTheme.typography.bodyMedium, color = c.texte2, textAlign = TextAlign.Center, maxLines = 2)
        Spacer(Modifier.height(18.dp))
        // Points du code
        Row(Modifier.offset(x = secousse.value.dp).height(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val n = maxOf(4, code.length)
            for (i in 0 until n) {
                val plein = i < code.length
                val t by animateFloatAsState(if (plein) 1f else 0.7f, label = "point")
                Box(Modifier.size(14.dp).scale(t).clip(CircleShape).background(if (plein) couleur else Color.Transparent)
                    .border(1.5.dp, if (plein) couleur else c.texte3, CircleShape))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                bloque > 0 -> "Clavier bloqué encore $bloque s"
                envoi -> "Envoi au PC Flux…"
                else -> "Votre code personnel (le même que sur le clavier de Flux)"
            },
            color = if (bloque > 0) c.attention else c.texte3, style = MaterialTheme.typography.labelMedium,
        )
        Spacer(Modifier.height(16.dp))
        val touches = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
        for (ligne in touches.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                for (t in ligne) {
                    Touche(t, couleur, actif = !envoi && bloque <= 0 && (t != "OK" || code.length >= 4)) {
                        retour.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        when (t) {
                            "⌫" -> code = code.dropLast(1)
                            "OK" -> envoyer()
                            else -> if (code.length < 8) code += t
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Text("Annuler", color = c.texte2, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = !envoi, onClick = fermer).padding(10.dp))
    }
}

@Composable
private fun Touche(t: String, couleur: Color, actif: Boolean, surClic: () -> Unit) {
    val c = Flux.c
    val source = remember { MutableInteractionSource() }
    val appuye by source.collectIsPressedAsState()
    val echelle by animateFloatAsState(if (appuye) 0.88f else 1f, label = "touche")
    val fond = when {
        t == "OK" -> if (actif) couleur else couleur.copy(alpha = 0.3f)
        t == "⌫" -> Color.Transparent
        appuye -> c.surface2
        else -> c.surface
    }
    Box(
        Modifier.size(72.dp).scale(echelle).clip(CircleShape).background(fond)
            .border(if (t == "⌫" || t == "OK") 0.dp else 1.dp, c.trait, CircleShape)
            .clickable(source, null, enabled = actif || t == "⌫", onClick = surClic),
        contentAlignment = Alignment.Center,
    ) {
        when (t) {
            "⌫" -> Icone(Ico.EFFACER, taille = 26.dp, couleur = c.texte2)
            "OK" -> Icone(Ico.VERIF, taille = 28.dp, couleur = Color.White, epaisseur = 2.6f)
            else -> Text(t, color = c.texte, fontSize = 28.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Sons de l'alarme sur ce téléphone : marche/arrêt, « Couper le son » pendant qu'il sonne, et écoute des sons. */
@Composable
private fun ReglageSons() {
    val c = Flux.c
    val ctx = LocalContext.current
    val actifs by SonsAlarme.actifs.collectAsState()
    val mode by SonsAlarme.mode.collectAsState()
    LaunchedEffect(Unit) { SonsAlarme.initialiser(ctx) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface)
            .border(1.dp, c.trait.copy(alpha = 0.7f), RoundedCornerShape(22.dp)).padding(16.dp),
    ) {
        AnimatedVisibility(mode != SonsAlarme.Mode.AUCUN) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFFF2D55))
                    .clickable { SonsAlarme.couper() }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icone(Ico.CLOCHE_BARREE, taille = 22.dp, couleur = Color.White, epaisseur = 2f)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Couper le son du téléphone", color = Color.White, style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold)
                    Text(when (mode) {
                        SonsAlarme.Mode.SIRENE -> "Sirène en cours"
                        SonsAlarme.Mode.ENTREE -> "Délai d'entrée en cours"
                        else -> "Délai de sortie en cours"
                    } + " · le PC Flux continue", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(c.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center) {
                Icone(if (actifs) Ico.CLOCHE_SIMPLE else Ico.CLOCHE_BARREE, taille = 22.dp, couleur = c.accentVif)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Sons sur ce téléphone", style = MaterialTheme.typography.titleSmall, color = c.texte)
                Text("Délais d'entrée / sortie et sirène, au volume des réveils", style = MaterialTheme.typography.bodySmall,
                    color = c.texte2)
            }
            Interrupteur(actifs) { SonsAlarme.activer(ctx, it) }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((m, nom, ico) in listOf(Triple(SonsAlarme.Mode.SORTIE, "Sortie", Ico.PORTE),
                                        Triple(SonsAlarme.Mode.ENTREE, "Entrée", Ico.HORLOGE),
                                        Triple(SonsAlarme.Mode.SIRENE, "Sirène", Ico.SIRENE))) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(50)).background(c.surface2)
                        .clickable { SonsAlarme.essayer(ctx, m) }.padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icone(ico, taille = 15.dp, couleur = c.texte2)
                    Spacer(Modifier.width(6.dp))
                    Text(nom, color = c.texte2, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text("Touchez pour écouter (3 s)", color = c.texte3, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 6.dp, start = 4.dp))
    }
}
