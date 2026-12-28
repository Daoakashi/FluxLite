package com.daoakashi.fluxlite.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.daoakashi.fluxlite.net.Camera
import com.daoakashi.fluxlite.net.Evenement
import com.daoakashi.fluxlite.ui.AppViewModel
import com.daoakashi.fluxlite.ui.icons.Ico
import com.daoakashi.fluxlite.ui.icons.Icone
import com.daoakashi.fluxlite.ui.theme.Flux
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val FORMAT_JOUR = SimpleDateFormat("EEEE d MMMM", Locale.FRANCE)
private val FORMAT_HEURE = SimpleDateFormat("HH:mm", Locale.FRANCE)

fun libelleJour(t: Double): String {
    val cal = Calendar.getInstance().apply { timeInMillis = (t * 1000).toLong() }
    val aujourdhui = Calendar.getInstance()
    val hier = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun meme(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return when {
        meme(cal, aujourdhui) -> "Aujourd'hui"
        meme(cal, hier) -> "Hier"
        else -> FORMAT_JOUR.format(Date((t * 1000).toLong())).replaceFirstChar { it.uppercase() }
    }
}

/** Journal en « rivière » : une ligne de temps verticale, un point coloré par événement, regroupés par jour. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcranJournal(vm: AppViewModel, surOuvrir: (Camera) -> Unit, basDePage: androidx.compose.ui.unit.Dp) {
    val c = Flux.c
    val j by vm.journal.collectAsState()
    val ec by vm.cameras.collectAsState()
    val liste = rememberLazyListState()
    var photo by remember { mutableStateOf<Evenement?>(null) }
    var video by remember { mutableStateOf<Evenement?>(null) }

    LaunchedEffect(Unit) { vm.chargerJournal() }
    val finAtteinte by remember {
        derivedStateOf { liste.layoutInfo.visibleItemsInfo.lastOrNull()?.index == liste.layoutInfo.totalItemsCount - 1 }
    }
    LaunchedEffect(finAtteinte) { if (finAtteinte && j.evenements.isNotEmpty()) vm.chargerJournal(reinitialiser = false) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 4.dp)) {
            Text("Journal", style = MaterialTheme.typography.headlineMedium, color = c.texte)
            Text("Alertes de vos caméras, les plus récentes en haut", style = MaterialTheme.typography.bodySmall, color = c.texte2)
        }
        // filtres par caméra
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Filtre("Toutes", j.filtreCamera == null) { vm.chargerJournal(camera = null) } }
            items(ec.cameras, key = { it.id }) { cam ->
                Filtre(if (cam.serveur.isNotBlank()) "${cam.nom} · ${cam.serveur}" else cam.nom, j.filtreCamera == cam.id) {
                    vm.chargerJournal(camera = cam.id)
                }
            }
        }
        PullToRefreshBox(isRefreshing = j.chargement && j.evenements.isEmpty(), onRefresh = { vm.chargerJournal() },
            modifier = Modifier.fillMaxSize()) {
            if (j.evenements.isEmpty() && !j.chargement) {
                Column(Modifier.fillMaxSize()) {
                    if (j.erreur != null) MessageVide(Ico.SERVEUR, "Journal indisponible", j.erreur!!)
                    else MessageVide(Ico.JOURNAL, "Rien à signaler", "Aucune alerte pour le moment. Tirez vers le bas pour actualiser.")
                }
            } else {
                LazyColumn(state = liste, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = basDePage + 16.dp),
                    modifier = Modifier.fillMaxSize()) {
                    var jourPrecedent = ""
                    for ((i, e) in j.evenements.withIndex()) {
                        val jour = libelleJour(e.heure)
                        if (jour != jourPrecedent) {
                            jourPrecedent = jour
                            item(key = "jour-$jour-$i") {
                                Text(jour, style = MaterialTheme.typography.titleSmall, color = c.texte2,
                                    modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 6.dp))
                            }
                        }
                        item(key = "${e.srv}-${e.id}") {
                            LigneEvenement(vm, e, premier = i == 0, dernier = i == j.evenements.lastIndex,
                                surPhoto = { if (e.clip) video = e else photo = e },
                                surCamera = { ec.cameras.firstOrNull { it.id == e.cameraId }?.let(surOuvrir) })
                        }
                    }
                    if (j.chargement) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), color = c.accent, strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }
    }
    photo?.let { e -> GrandePhoto(vm, e) { photo = null } }
    video?.let { e -> LecteurClip(vm, e) { video = null } }
}

@Composable
private fun Filtre(texte: String, choisi: Boolean, onClick: () -> Unit) {
    val c = Flux.c
    Text(
        texte, color = if (choisi) Color.White else c.texte2, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (choisi) c.accent else c.surface)
            .border(1.dp, if (choisi) c.accent else c.trait, RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun photoEvenement(vm: AppViewModel, e: Evenement): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, e.srv, e.id) {
        if (e.photo) value = runCatching { vm.apiDe(e.srv)?.photo(e.id)?.asImageBitmap() }.getOrNull()
    }
    return image
}

@Composable
private fun LigneEvenement(vm: AppViewModel, e: Evenement, premier: Boolean, dernier: Boolean, surPhoto: () -> Unit, surCamera: () -> Unit) {
    val c = Flux.c
    val couleur = when {
        e.prioritaire -> c.listeNoire
        e.niveau == "alerte" -> c.personne
        e.niveau == "video" -> c.visage
        else -> c.accentVif
    }
    val image = photoEvenement(vm, e)
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        Text(FORMAT_HEURE.format(Date((e.heure * 1000).toLong())), style = MaterialTheme.typography.labelMedium,
            color = c.texte2, modifier = Modifier.width(46.dp).padding(top = 18.dp))
        // la rivière
        Box(Modifier.width(22.dp).fillMaxHeight()) {
            Canvas(Modifier.fillMaxSize()) {
                val x = size.width / 2
                val trait = c.trait
                drawLine(trait, Offset(x, if (premier) 26.dp.toPx() else 0f), Offset(x, if (dernier) 26.dp.toPx() else size.height), 2.dp.toPx())
                drawCircle(couleur.copy(alpha = 0.25f), 9.dp.toPx(), Offset(x, 26.dp.toPx()))
                drawCircle(couleur, 5.dp.toPx(), Offset(x, 26.dp.toPx()))
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.weight(1f).padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(c.surface)
                .border(1.dp, if (e.prioritaire) c.listeNoire.copy(alpha = 0.6f) else c.trait.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                .clickable(onClick = if (e.photo || e.clip) surPhoto else surCamera).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (e.prioritaire) Text("LISTE NOIRE", style = MaterialTheme.typography.labelSmall, color = c.listeNoire)
                Text(e.texte, style = MaterialTheme.typography.bodyMedium, color = c.texte, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icone(Ico.CAMERAS, taille = 14.dp, couleur = c.texte3)
                    Spacer(Modifier.width(5.dp))
                    Text(if (e.serveur.isNotBlank()) "${e.camera} · ${e.serveur}" else e.camera,
                        style = MaterialTheme.typography.bodySmall, color = c.texte3, maxLines = 1)
                }
            }
            if (e.clip) {
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(92.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp)).background(c.video),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(50)).background(c.accent), contentAlignment = Alignment.Center) {
                        Icone(Ico.LIRE, taille = 18.dp, couleur = Color.White)
                    }
                }
            } else if (e.photo) {
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(92.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp)).background(c.video),
                    contentAlignment = Alignment.Center) {
                    if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icone(Ico.PHOTO, taille = 18.dp, couleur = c.texte3)
                }
            }
        }
    }
}

@Composable
private fun GrandePhoto(vm: AppViewModel, e: Evenement, fermer: () -> Unit) {
    val image = photoEvenement(vm, e)
    var export by remember { mutableStateOf(false) }
    if (export) DialogueExport(vm, e) { export = false }
    Visionneuse(e, fermer, exporter = if (vm.peutExporter(e.srv)) ({ export = true }) else null) { modZoom ->
        if (image != null) Image(image, e.texte, modZoom.fillMaxSize(), contentScale = ContentScale.Fit)
        else CircularProgressIndicator(color = Flux.c.accent)
    }
}

/**
 * Photo ou vidéo d'un événement en grand : pincer pour zoomer (jusqu'à ×6) et glisser pour se déplacer, double toucher
 * pour zoomer/revenir, bouton plein écran horizontal. Sur un téléphone, c'est ce qui permet de voir la détection.
 */
@Composable
private fun Visionneuse(e: Evenement, fermer: () -> Unit, controles: @Composable (() -> Unit)? = null,
                        exporter: (() -> Unit)? = null, contenu: @Composable (Modifier) -> Unit) {
    val c = Flux.c
    val contexte = androidx.compose.ui.platform.LocalContext.current
    val activite = contexte as? android.app.Activity
    var pleinEcran by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(1f) }
    var decalage by remember { mutableStateOf(Offset.Zero) }
    androidx.compose.runtime.DisposableEffect(pleinEcran) {
        activite?.requestedOrientation = if (pleinEcran) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose { activite?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    val modZoom = Modifier.graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = decalage.x; translationY = decalage.y }
    val gestes = Modifier
        .pointerInput(Unit) {
            detectTransformGestures { _, deplacement, z, _ ->
                zoom = (zoom * z).coerceIn(1f, 6f)
                // on ne sort pas de l'image : décalage borné par l'agrandissement
                val maxX = size.width * (zoom - 1f) / 2f
                val maxY = size.height * (zoom - 1f) / 2f
                decalage = if (zoom <= 1.01f) Offset.Zero
                else Offset((decalage.x + deplacement.x).coerceIn(-maxX, maxX), (decalage.y + deplacement.y).coerceIn(-maxY, maxY))
            }
        }
        .pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { p ->
                if (zoom > 1.05f) { zoom = 1f; decalage = Offset.Zero }
                else {
                    zoom = 2.5f
                    val maxX = size.width * 1.5f / 2f
                    val maxY = size.height * 1.5f / 2f
                    decalage = ((Offset(size.width / 2f, size.height / 2f) - p) * 1.5f).let {
                        Offset(it.x.coerceIn(-maxX, maxX), it.y.coerceIn(-maxY, maxY))
                    }
                }
            })
        }
    val boutons: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (zoom > 1.05f) {
                Text("×${"%.1f".format(zoom)}", color = Color.White, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x99000000))
                        .clickable { zoom = 1f; decalage = Offset.Zero }.padding(horizontal = 10.dp, vertical = 6.dp))
                Spacer(Modifier.width(8.dp))
            }
            exporter?.let {
                BoutonIcone(it, fond = Color(0x99000000), description = "Exporter (police, preuve, droit d'accès)") {
                    Icone(Ico.TELECHARGER, couleur = Color.White)
                }
                Spacer(Modifier.width(8.dp))
            }
            BoutonIcone({ pleinEcran = !pleinEcran }, fond = if (pleinEcran) c.accent else Color(0x99000000),
                description = if (pleinEcran) "Quitter le plein écran" else "Plein écran horizontal") {
                Icone(Ico.PLEIN_ECRAN, couleur = Color.White)
            }
            if (pleinEcran) {
                Spacer(Modifier.width(8.dp))
                BoutonIcone(fermer, fond = Color(0x99000000), description = "Fermer") { Icone(Ico.FERMER, couleur = Color.White) }
            }
        }
    }
    Dialog(fermer, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        if (pleinEcran) {
            Box(Modifier.fillMaxSize().background(Color.Black).clipToBounds().then(gestes), contentAlignment = Alignment.Center) {
                contenu(modZoom)
                Box(Modifier.align(Alignment.TopEnd).padding(16.dp)) { boutons() }
                controles?.let { Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp)) { it() } }
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp)).background(c.panneau)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black).clipToBounds().then(gestes),
                    contentAlignment = Alignment.Center) {
                    contenu(modZoom)
                    Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) { boutons() }
                }
                controles?.let { Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)) { it() } }
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.texte, style = MaterialTheme.typography.titleSmall, color = c.texte)
                        Text("${e.camera} · ${libelleJour(e.heure)} à ${FORMAT_HEURE.format(Date((e.heure * 1000).toLong()))}",
                            style = MaterialTheme.typography.bodySmall, color = c.texte2)
                        if (zoom <= 1.05f) Text("Pincez pour zoomer · double toucher pour agrandir", style = MaterialTheme.typography.labelSmall,
                            color = c.texte3)
                    }
                    BoutonIcone(fermer, fond = c.surface2, description = "Fermer") { Icone(Ico.FERMER) }
                }
            }
        }
    }
}

/** Vidéo d'un passage : téléchargée depuis le PC Flux (droit « journal »), puis lue sur le téléphone (zoom possible). */
@Composable
private fun LecteurClip(vm: AppViewModel, e: Evenement, fermer: () -> Unit) {
    val c = Flux.c
    val contexte = androidx.compose.ui.platform.LocalContext.current
    var fichier by remember { mutableStateOf<java.io.File?>(null) }
    var erreur by remember { mutableStateOf<String?>(null) }
    var progres by remember { mutableStateOf(0f) }
    val lecteur = remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var enLecture by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(0) }
    var duree by remember { mutableStateOf(0) }
    var ratio by remember { mutableStateOf(16f / 9f) }
    LaunchedEffect(e.srv, e.id) {
        val dossier = java.io.File(contexte.cacheDir, "clips").apply { mkdirs() }
        // petit cache : on garde les 12 dernières vidéos vues
        dossier.listFiles()?.sortedByDescending { it.lastModified() }?.drop(12)?.forEach { it.delete() }
        val nom = "${e.srv.filter { it.isLetterOrDigit() }.take(12)}_${e.id}.mp4"
        try {
            val api = vm.apiDe(e.srv) ?: throw IllegalStateException("Ce PC Flux n'est pas connecté.")
            fichier = api.telechargerClip(e.id, java.io.File(dossier, nom)) { progres = it }
        } catch (ex: kotlinx.coroutines.CancellationException) {
            throw ex
        } catch (ex: Exception) {
            erreur = when ((ex as? com.daoakashi.fluxlite.net.ErreurApi)?.code) {
                403 -> "Vous n'avez pas le droit de voir les vidéos de cette caméra (droit « journal »)."
                404, 410 -> "Cette vidéo n'est plus sur le PC (effacée pour faire de la place, ou trop ancienne)."
                else -> ex.message ?: "Vidéo indisponible."
            }
        }
    }
    // avancement de la lecture
    LaunchedEffect(lecteur.value, enLecture) {
        while (enLecture) {
            lecteur.value?.let { runCatching { position = it.currentPosition } }
            kotlinx.coroutines.delay(200)
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { lecteur.value?.let { runCatching { it.stop() }; it.release() }; lecteur.value = null }
    }
    val controles: (@Composable () -> Unit)? = if (fichier != null && erreur == null) ({
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            BoutonIcone({
                val l = lecteur.value ?: return@BoutonIcone
                if (l.isPlaying) { l.pause(); enLecture = false }
                else { if (duree > 0 && position >= duree - 300) l.seekTo(0); l.start(); enLecture = true }
            }, description = if (enLecture) "Pause" else "Lecture") {
                if (enLecture) Text("❚❚", color = Color.White, style = MaterialTheme.typography.labelLarge)
                else Icone(Ico.LIRE, couleur = Color.White)
            }
            androidx.compose.material3.Slider(
                value = if (duree > 0) position.toFloat() / duree else 0f,
                onValueChange = { v -> lecteur.value?.let { l -> val p = (v * duree).toInt(); l.seekTo(p); position = p } },
                modifier = Modifier.weight(1f),
                colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
            )
            Text("${position / 1000}/${duree / 1000} s", color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp))
        }
    }) else null
    var export by remember { mutableStateOf(false) }
    if (export) DialogueExport(vm, e) { export = false }
    Visionneuse(e, fermer, controles, exporter = if (vm.peutExporter(e.srv)) ({ export = true }) else null) { modZoom ->
        val f = fichier
        when {
            erreur != null -> Text(erreur!!, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(20.dp))
            f != null -> androidx.compose.ui.viewinterop.AndroidView(
                // TextureView (et non VideoView) : l'image se laisse agrandir et déplacer comme une photo
                factory = { ctx ->
                    android.view.TextureView(ctx).apply {
                        surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                                val l = lecteur.value ?: android.media.MediaPlayer().also { mp ->
                                    try {
                                        mp.setDataSource(f.path)
                                        mp.setOnPreparedListener { p ->
                                            duree = p.duration
                                            if (p.videoWidth > 0 && p.videoHeight > 0) ratio = p.videoWidth.toFloat() / p.videoHeight
                                            p.start(); enLecture = true
                                        }
                                        mp.setOnCompletionListener { enLecture = false; position = duree }
                                        mp.setOnErrorListener { _, _, _ -> erreur = "Lecture impossible sur ce téléphone."; true }
                                        mp.prepareAsync()
                                    } catch (ex: Exception) {
                                        erreur = "Lecture impossible sur ce téléphone."
                                    }
                                    lecteur.value = mp
                                }
                                l.setSurface(android.view.Surface(st))
                            }
                            override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
                            override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean {
                                lecteur.value?.setSurface(null)  // passage plein écran : le lecteur continue sur la nouvelle surface
                                return true
                            }
                            override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
                        }
                    }
                },
                modifier = modZoom.aspectRatio(ratio, matchHeightConstraintsFirst = true),
            )
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = c.accent)
                if (progres > 0f) Text("${(progres * 100).toInt()} %", color = Color.White,
                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

private val MOTIFS_EXPORT = listOf(
    "police" to "Police ou justice (plainte, réquisition)",
    "preuve" to "Preuve d'un vol ou d'un sinistre (assureur, avocat)",
    "acces" to "Droit d'accès d'une personne filmée",
)

/**
 * Export encadré (avis juridique du 28/12/2026) : motif obligatoire, avertissement accepté, double authentification.
 * Le PC Flux gèle l'original (empreinte SHA-256) et inscrit l'export au registre ; le téléphone ne reçoit qu'une copie
 * filigranée, gardée 7 jours dans son stockage privé, partageable seulement vers la police ou la personne filmée.
 */
@Composable
private fun DialogueExport(vm: AppViewModel, e: Evenement, fermer: () -> Unit) {
    val c = Flux.c
    val contexte = androidx.compose.ui.platform.LocalContext.current
    val erreur by vm.erreurDialogue.collectAsState()
    val occupe by vm.occupe.collectAsState()
    var resultat by remember { mutableStateOf<Pair<com.daoakashi.fluxlite.net.ReponseExport, java.io.File?>?>(null) }
    val fermerTout = { vm.erreurDialogue.value = null; fermer() }
    val r = resultat
    if (r != null) {
        val (rep, fichier) = r
        androidx.compose.material3.AlertDialog(
            onDismissRequest = fermerTout, containerColor = c.panneau,
            icon = { Icone(Ico.BOUCLIER, couleur = c.accent) },
            title = { Text("Export n° ${rep.id} inscrit au registre", color = c.texte) },
            text = {
                Text(buildString {
                    append("L'original est gelé sur le PC Flux (dossier « preuves ») avec son empreinte :\n")
                    append(rep.empreinte.chunked(16).joinToString(" ")); append("\n\n")
                    if (fichier != null) append("La copie filigranée reste dans FluxLite (jamais dans la galerie) et s'efface " +
                        "d'elle-même dans ${rep.effacerApresJours} jours. Partagez-la seulement avec le destinataire déclaré.")
                    else append("Pour un assureur ou un avocat, remettez la copie depuis le PC Flux (dossier « preuves ») : " +
                        "elle ne passe pas par le téléphone.")
                }, color = c.texte2, style = MaterialTheme.typography.bodyMedium)
            },
            confirmButton = {
                if (fichier != null) TextButton({
                    val uri = androidx.core.content.FileProvider.getUriForFile(contexte, "${contexte.packageName}.exports", fichier)
                    val envoi = android.content.Intent(android.content.Intent.ACTION_SEND)
                        .setType(if (rep.type == "video") "video/mp4" else "image/jpeg")
                        .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        .putExtra(android.content.Intent.EXTRA_SUBJECT, "Flux — export n° ${rep.id}")
                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    contexte.startActivity(android.content.Intent.createChooser(envoi, "Envoyer l'export n° ${rep.id}"))
                }) { Text("Envoyer au destinataire") }
                else TextButton(fermerTout) { Text("Compris") }
            },
            dismissButton = { if (fichier != null) TextButton(fermerTout) { Text("Fermer", color = c.texte2) } },
        )
        return
    }
    FormulaireExport(e.clip, erreur, occupe, fermerTout) { motif, reference, destinataire ->
        vm.exporter(e, motif, reference, destinataire) { rep, f -> resultat = rep to f }
    }
}

/** Formulaire d'export : motif, référence, destinataire, avertissement à accepter. */
@Composable
internal fun FormulaireExport(video: Boolean, erreur: String?, occupe: Boolean, fermer: () -> Unit,
                              valider: (String, String, String) -> Unit) {
    val c = Flux.c
    var motif by remember { mutableStateOf("police") }
    var reference by remember { mutableStateOf("") }
    var destinataire by remember { mutableStateOf("") }
    var lu by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = fermer, containerColor = c.panneau,
        icon = { Icone(Ico.TELECHARGER, couleur = c.accent) },
        title = { Text("Exporter ${if (video) "la vidéo" else "la photo"}", color = c.texte) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pour quel motif ?", style = MaterialTheme.typography.titleSmall, color = c.texte)
                for ((cle, libelle) in MOTIFS_EXPORT) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .clickable { motif = cle }, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.RadioButton(motif == cle, { motif = cle },
                        colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = c.accent))
                    Text(libelle, style = MaterialTheme.typography.bodyMedium, color = c.texte)
                }
                Champ(reference, { reference = it.take(120) }, if (motif == "police") "N° de procès-verbal ou de plainte" else "Référence (dossier, sinistre…)",
                    aide = if (motif == "police") "Obligatoire pour la police" else "Facultatif")
                Champ(destinataire, { destinataire = it.take(120) }, when (motif) {
                    "police" -> "Service de police (ex. : zone de police Nord)"
                    "acces" -> "Personne qui a demandé ses images"
                    else -> "Destinataire (assureur, avocat…)"
                })
                Text("Avertissement", style = MaterialTheme.typography.titleSmall, color = c.texte)
                Text("Ces images montrent des personnes : ce sont des données personnelles protégées (RGPD, loi caméras du " +
                    "21 mars 2007). Vous pouvez les remettre seulement à la police ou à la justice, à la personne filmée qui " +
                    "exerce son droit d'accès (en floutant les autres personnes), ou pour la preuve d'un vol ou d'un sinistre. " +
                    "Les publier, les montrer à des tiers ou les garder hors de ce motif est interdit et peut être puni.\n\n" +
                    "Vous en êtes responsable, avec l'exploitant des caméras. DMS Security, éditeur de Flux, ne voit pas ces " +
                    "images et ne répond pas de leur usage après l'export. L'export est inscrit au registre (qui, quand, motif) " +
                    "et la copie porte un filigrane à votre nom.",
                    style = MaterialTheme.typography.bodySmall, color = c.texte2)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { lu = !lu }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(lu, { lu = it }, colors = CheckboxDefaults.colors(checkedColor = c.accent, uncheckedColor = c.texte2))
                    Text("J'ai lu l'avertissement et j'exporte pour ce motif uniquement", style = MaterialTheme.typography.bodyMedium, color = c.texte)
                }
                erreur?.let { Text(it, color = c.danger, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({ valider(motif, reference, destinataire) },
                enabled = lu && !occupe && (motif != "police" || reference.isNotBlank())) { Text(if (occupe) "Export…" else "Exporter") }
        },
        dismissButton = { TextButton(fermer) { Text("Annuler", color = c.texte2) } },
    )
}
