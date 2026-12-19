package com.github.damontecres.wholphin.ui.nav

import android.graphics.Bitmap
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.roundToInt

/**
 * A blurred picture of the screen as it is now (backdrop and page), for behind the search panel.
 * Taken once when the panel opens: a small copy is blurred, and drawn stretched it is soft enough,
 * which costs far less than blurring the live screen on every frame (and works on every Android
 * version). Null when there is none
 */
val LocalBlurredScreen = compositionLocalOf<suspend () -> ImageBitmap?> { { null } }

/** A blurred, small copy of what [layer] last drew (see LocalBlurredScreen) */
suspend fun blurredSnapshot(layer: GraphicsLayer): ImageBitmap? =
    try {
        val shot = layer.toImageBitmap().asAndroidBitmap()
        withContext(Dispatchers.Default) {
            // A hardware bitmap can't be read, so a software copy first
            val soft = if (shot.config == Bitmap.Config.HARDWARE) shot.copy(Bitmap.Config.ARGB_8888, false) else shot
            val width = SnapshotWidth
            val height = (soft.height * width.toFloat() / soft.width).roundToInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(soft, width, height, true)
            boxBlur(small, SnapshotBlurRadius, SnapshotBlurPasses).asImageBitmap()
        }
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        Timber.w(ex, "Could not take a blurred picture of the screen")
        null
    }

// A few box blurs one after another come close to a smooth (gaussian) blur
private fun boxBlur(
    source: Bitmap,
    radius: Int,
    passes: Int,
): Bitmap {
    val w = source.width
    val h = source.height
    var pixels = IntArray(w * h).also { source.getPixels(it, 0, w, 0, 0, w, h) }
    var buffer = IntArray(w * h)
    repeat(passes) {
        blurLine(pixels, buffer, w, h, radius, horizontal = true)
        blurLine(buffer, pixels, w, h, radius, horizontal = false)
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

private fun blurLine(
    from: IntArray,
    to: IntArray,
    w: Int,
    h: Int,
    radius: Int,
    horizontal: Boolean,
) {
    val lines = if (horizontal) h else w
    val length = if (horizontal) w else h
    val size = radius * 2 + 1
    for (line in 0 until lines) {
        fun at(i: Int): Int {
            val c = i.coerceIn(0, length - 1)
            return if (horizontal) line * w + c else c * w + line
        }
        var a = 0
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val p = from[at(i)]
            a += p ushr 24
            r += (p shr 16) and 0xFF
            g += (p shr 8) and 0xFF
            b += p and 0xFF
        }
        for (i in 0 until length) {
            to[at(i)] = ((a / size) shl 24) or ((r / size) shl 16) or ((g / size) shl 8) or (b / size)
            val out = from[at(i - radius)]
            val inn = from[at(i + radius + 1)]
            a += (inn ushr 24) - (out ushr 24)
            r += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
            g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
            b += (inn and 0xFF) - (out and 0xFF)
        }
    }
}

// The blurred copy's width in pixels, and how strongly it is blurred (my guesses: about the 24 dp
// blur of a full screen)
private const val SnapshotWidth = 240
private const val SnapshotBlurRadius = 2
private const val SnapshotBlurPasses = 3
