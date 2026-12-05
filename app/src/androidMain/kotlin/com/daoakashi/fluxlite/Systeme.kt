package com.daoakashi.fluxlite

import android.os.Build

actual val systeme: String = "Android ${Build.VERSION.RELEASE}"

actual fun maintenantMs(): Long = System.currentTimeMillis()
