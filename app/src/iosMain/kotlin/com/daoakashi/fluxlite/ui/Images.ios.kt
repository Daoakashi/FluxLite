package com.daoakashi.fluxlite.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

actual fun decoderImage(jpeg: ByteArray): ImageBitmap? =
    runCatching { Image.makeFromEncoded(jpeg).toComposeImageBitmap() }.getOrNull()
