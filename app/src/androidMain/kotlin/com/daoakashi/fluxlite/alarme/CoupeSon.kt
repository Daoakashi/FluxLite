package com.daoakashi.fluxlite.alarme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Bouton « Couper le son du téléphone » de la notification d'alarme (le PC Flux, lui, continue). */
class CoupeSon : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = SonsAlarme.couper()
}
