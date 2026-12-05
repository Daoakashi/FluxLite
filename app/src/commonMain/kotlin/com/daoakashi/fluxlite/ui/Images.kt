package com.daoakashi.fluxlite.ui

import androidx.compose.ui.graphics.ImageBitmap

/** JPEG -> image affichable (BitmapFactory sur Android, Skia sur iOS) ; null si illisible. */
expect fun decoderImage(jpeg: ByteArray): ImageBitmap?
