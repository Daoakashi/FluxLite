package com.daoakashi.fluxlite

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.datastore.preferences.preferencesDataStore
import com.daoakashi.fluxlite.alarme.LecteurSons
import com.daoakashi.fluxlite.data.Cloche
import com.daoakashi.fluxlite.data.Reglages
import com.daoakashi.fluxlite.net.Evenement
import com.daoakashi.fluxlite.net.Plateforme
import com.daoakashi.fluxlite.net.Relais
import com.daoakashi.fluxlite.net.ReseauAndroid
import com.daoakashi.fluxlite.net.Services
import com.daoakashi.fluxlite.notif.AlertService
import com.daoakashi.fluxlite.notif.Notifications
import com.daoakashi.fluxlite.update.EtatMaj
import com.daoakashi.fluxlite.update.MiseAJour
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit

/** Fichier des réglages (le même qu'avant FluxLite 1.7 : rien n'est perdu à la mise à jour). */
private val Context.magasin by preferencesDataStore(name = "fluxlite")

class FluxLiteApp : Application() {
    lateinit var appli: Appli
        private set
    val reglages: Reglages get() = appli.reglages
    val portee: CoroutineScope get() = appli.portee

    /** Activité au premier plan (lecteur de QR code). */
    private var activite = WeakReference<Activity>(null)

    override fun onCreate() {
        super.onCreate()
        Plateforme.installer(ReseauAndroid, ServicesAndroid(this), InfosAppli.Valeurs(
            version = BuildConfig.VERSION_NAME,
            appareil = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
            site = BuildConfig.SITE_URL,
            plateforme = "android",
        ))
        appli = Appli(magasin)
        Notifications.creerCanaux(this)
        // Retour sur un WiFi (ou changement de réseau) : on réessaie tout de suite le chemin direct.
        runCatching {
            getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = Relais.oublierEchecs()
                })
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) { activite = WeakReference(a) }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    fun activiteCourante(): Activity? = activite.get()
}

/** Services Android pour le code commun. */
private class ServicesAndroid(private val app: FluxLiteApp) : Services {
    private fun lancer(i: Intent) {
        runCatching { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    override fun ouvrirLien(url: String) = lancer(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    override fun envoyerMail(adresse: String, sujet: String, corps: String) =
        lancer(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$adresse")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(adresse))
            putExtra(Intent.EXTRA_SUBJECT, sujet)
            putExtra(Intent.EXTRA_TEXT, corps)
        })

    override fun partager(titre: String, texte: String) =
        lancer(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, titre); putExtra(Intent.EXTRA_TEXT, texte)
        }, titre))

    override fun scannerQr(fini: (String?) -> Unit, echec: () -> Unit) {
        val contexte: Context = app.activiteCourante() ?: app
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
        GmsBarcodeScanning.getClient(contexte, options).startScan()
            .addOnSuccessListener { code -> fini(code.rawValue.orEmpty()) }
            .addOnCanceledListener { fini(null) }
            .addOnFailureListener { echec() }
    }

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    }

    override suspend fun lireUrl(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (r.isSuccessful) r.body?.string() else null
            }
        }.getOrNull()
    }

    override val arrierePlanPossible = true

    override fun demarrerVeille(arrierePlan: Boolean) {
        if (arrierePlan) AlertService.demarrer(app)
    }

    override fun arreterVeille() = AlertService.arreter(app)

    override val nouvelleVersion: StateFlow<String?> = MiseAJour.etat
        .map { (it as? EtatMaj.Disponible)?.v?.versionName }
        .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.Eagerly, null)

    override suspend fun verifierMaj(silencieux: Boolean) {
        if (silencieux && MiseAJour.etat.value != EtatMaj.Rien) return
        MiseAJour.verifier(silencieux)
    }

    override val sons: LecteurSons = LecteurAndroid(app)

    override fun notifierAlarme(titre: String?, texte: String) = Notifications.alarme(app, titre, texte)

    override fun notifierAlerte(e: Evenement, photo: ByteArray?, cloche: Cloche, regroupees: Int) =
        Notifications.alerte(app, e, photo?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }, cloche, regroupees)

    override fun notifierMessage(titre: String, texte: String, id: Int) = Notifications.message(app, titre, texte, id)
}

/** Sons de l'alarme : flux « alarme » d'Android (volume des réveils, passe même en mode silencieux). */
private class LecteurAndroid(private val app: Context) : LecteurSons {
    private val prefs = app.getSharedPreferences("alarme", Context.MODE_PRIVATE)
    private var pool: SoundPool? = null
    private var idSortie = 0
    private var idEntree = 0
    private var idSirene = 0
    private var fluxSirene = 0

    override fun charger() {
        if (pool != null) return
        val attr = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attr).build().also {
            idSortie = it.load(app, R.raw.alarme_sortie, 1)
            idEntree = it.load(app, R.raw.alarme_entree, 1)
            idSirene = it.load(app, R.raw.alarme_sirene, 1)
        }
    }

    override fun bip(entree: Boolean) {
        pool?.play(if (entree) idEntree else idSortie, 1f, 1f, 1, 0, 1f)
    }

    override fun sirene(marche: Boolean) {
        val p = pool ?: return
        if (marche && fluxSirene == 0) fluxSirene = p.play(idSirene, 1f, 1f, 2, -1, 1f)
        if (!marche && fluxSirene != 0) { p.stop(fluxSirene); fluxSirene = 0 }
    }

    override var actifs: Boolean
        get() = prefs.getBoolean("sons", true)
        set(v) { prefs.edit().putBoolean("sons", v).apply() }
}
