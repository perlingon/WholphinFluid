package com.github.damontecres.wholphin.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import com.github.damontecres.wholphin.ui.nav.areaLuminance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.pow

/**
 * How a logo is coloured, worked out from its own pixels
 *
 * @param monochrome true when the logo is only greys (white, black or anything in between);
 * coloured logos are never recoloured
 * @param luminance average brightness of the logo's solid pixels, 0 (black) to 1 (white)
 */
data class LogoTone(
    val monochrome: Boolean,
    val luminance: Float,
)

/**
 * Keeps a logo readable on whatever it is drawn over: a monochrome logo is inverted (white
 * becomes black and the other way round) when that gives it better contrast with the picture behind it. Used wherever a logo is drawn:
 *  - title logos over the page backdrop: [filterFor] with BackdropContrast.headerLevel
 *  - logos on cards: [filterFor] with [cornerLevel] of the card's picture (see ChapterCardLogo)
 *
 * What is learnt (a logo's tone, how light a card picture is in its logo corner) is kept in
 * snapshot maps, so a logo that is already on screen switches as soon as the answer arrives, and
 * [preload] can have the answers ready before the logo is first drawn
 */
object LogoContrast {
    // A pixel counts as grey when its red, green and blue differ by at most this much (0-255),
    // which leaves room for anti-aliasing and compression noise
    const val GREY_MAX_CHROMA = 36

    // A logo counts as monochrome when at least this share of its solid pixels is grey. Strict,
    // since a logo with a little colour in it (a red splash in a grey logo) can't be inverted
    const val GREY_MIN_SHARE = 0.99f

    // How solid (0-255) a pixel has to be to count as part of the logo
    const val SOLID_ALPHA = 128

    // Snapshot maps: reading one in a composable makes it redraw when the entry arrives. Cleared
    // when they grow too big, the answers are cheap to find again
    private const val MAX_ENTRIES = 600
    private val tones = mutableStateMapOf<String, LogoTone>()
    private val corners = mutableStateMapOf<String, Float>()

    // The darkest fifth of the same area: a dark logo only works when even this is light
    private val cornersDark = mutableStateMapOf<String, Float>()

    // The average colour (ARGB) of the lighter half of the same area, for a light fade behind a dark logo
    private val cornerColours = mutableStateMapOf<String, Int>()
    private val preloadSlots = Semaphore(2)

    /**
     * What identifies a logo whatever size it was asked for in: the address without its size,
     * format and quality parameters, but with the image tag
     */
    fun keyOf(url: String): String {
        val uri = Uri.parse(url)
        return (uri.path ?: url) + "|" + (uri.getQueryParameter("tag") ?: "")
    }

    fun get(url: String?): LogoTone? = url?.let { tones[keyOf(it)] }

    fun put(
        url: String,
        tone: LogoTone,
    ) {
        if (tones.size > MAX_ENTRIES) tones.clear()
        tones[keyOf(url)] = tone
    }

    /**
     * Loads a small copy of the logo so its tone is known before it is first drawn. Does nothing
     * when it is known already. Two at a time at most
     */
    suspend fun preload(
        context: Context,
        url: String?,
    ) {
        if (url == null || get(url) != null) return
        preloadSlots.withPermit {
            if (get(url) != null) return
            try {
                context.imageLoader.execute(
                    ImageRequest
                        .Builder(context)
                        .data(url)
                        .size(PRELOAD_SIZE_PX, PRELOAD_SIZE_PX)
                        .allowHardware(false)
                        .transformations(LogoToneTransformation(url))
                        .build(),
                )
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // Not worth more than the logo being drawn without the check
            }
        }
    }

    private const val PRELOAD_SIZE_PX = 160

    // Where a card's logo sits: left, top, right, bottom as shares of the picture
    val CARD_LOGO_AREA = listOf(0f, 0.55f, 0.55f, 1f)

    // The picture behind a card's logo is judged by its lightest fifth (the same rule as for the
    // page backdrop)
    private const val CARD_PERCENTILE = 0.8f

    /** How light the corner of the card picture at [imageUrl], where the logo sits, is (relative luminance). Null until known */
    fun cornerLevel(imageUrl: String?): Float? = imageUrl?.let { corners[it] }

    /** How light the darkest fifth of that corner is; a dark logo reads well only if this is light too */
    fun cornerDarkLevel(imageUrl: String?): Float? = imageUrl?.let { cornersDark[it] }

    /** The average colour of the lighter half of that corner (ARGB), null until known */
    fun cornerColour(imageUrl: String?): Int? = imageUrl?.let { cornerColours[it] }

    /**
     * Whether a logo is too close in brightness to the picture behind it to be read well, so it
     * needs a shadow. Compares the logo's average brightness with the lightest fifth of its corner
     * (which is darkened by [fadeDarkening], the share the card's dark fade takes off), as a
     * contrast ratio; below [SHADOW_BELOW_CONTRAST] it is too close. False while either is unknown
     */
    fun needsShadow(
        tone: LogoTone?,
        imageUrl: String?,
        fadeDarkening: Float,
    ): Boolean {
        val corner = imageUrl?.let { corners[it] } ?: return false
        val logo = (tone ?: return false).luminance.toDouble().pow(2.2)
        val back = corner * (1.0 - fadeDarkening)
        val ratio = (maxOf(logo, back) + 0.05) / (minOf(logo, back) + 0.05)
        return ratio < SHADOW_BELOW_CONTRAST
    }

    // A logo whose contrast with the picture behind it is below this ratio gets a shadow
    // (3 is the usual minimum for large text; a guess for logos)
    const val SHADOW_BELOW_CONTRAST = 3.0

    internal fun putCorner(
        imageUrl: String,
        bitmap: Bitmap,
        area: List<Float> = CARD_LOGO_AREA,
    ) {
        if (corners.size > MAX_ENTRIES) {
            corners.clear()
            cornersDark.clear()
            cornerColours.clear()
        }
        // The bottom left part of the card, where ChapterCardLogo draws the logo
        corners[imageUrl] = areaLuminance(bitmap, area[0], area[1], area[2], area[3], CARD_PERCENTILE)
        cornersDark[imageUrl] = areaLuminance(bitmap, area[0], area[1], area[2], area[3], 1f - CARD_PERCENTILE)
        cornerColours[imageUrl] = lighterHalfColour(bitmap, area)
    }

    // Averages the lighter half of the area's pixels (sampled, not every one)
    private fun lighterHalfColour(
        bitmap: Bitmap,
        area: List<Float>,
    ): Int {
        val x0 = (bitmap.width * area[0]).toInt().coerceIn(0, bitmap.width - 1)
        val y0 = (bitmap.height * area[1]).toInt().coerceIn(0, bitmap.height - 1)
        val x1 = (bitmap.width * area[2]).toInt().coerceIn(x0 + 1, bitmap.width)
        val y1 = (bitmap.height * area[3]).toInt().coerceIn(y0 + 1, bitmap.height)
        val stepX = maxOf(1, (x1 - x0) / 40)
        val stepY = maxOf(1, (y1 - y0) / 25)
        val samples = ArrayList<Int>()
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                samples.add(bitmap.getPixel(x, y))
                x += stepX
            }
            y += stepY
        }

        fun luma(p: Int) = 0.299 * ((p shr 16) and 0xFF) + 0.587 * ((p shr 8) and 0xFF) + 0.114 * (p and 0xFF)
        val lighter = samples.sortedBy { luma(it) }.takeLast(maxOf(1, samples.size / 2))
        val r = lighter.sumOf { (it shr 16) and 0xFF } / lighter.size
        val g = lighter.sumOf { (it shr 8) and 0xFF } / lighter.size
        val b = lighter.sumOf { it and 0xFF } / lighter.size
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun hasCorner(imageUrl: String) = corners.containsKey(imageUrl)

    /**
     * Turns every colour into its opposite and keeps the alpha, so a white logo becomes black
     * and any grey shading inside it stays visible, just reversed
     */
    val invertFilter: ColorFilter =
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f,
                    0f,
                    0f,
                    0f,
                    255f,
                    0f,
                    -1f,
                    0f,
                    0f,
                    255f,
                    0f,
                    0f,
                    -1f,
                    0f,
                    255f,
                    0f,
                    0f,
                    0f,
                    1f,
                    0f,
                ),
            ),
        )

    /**
     * The filter to draw a logo with: inverted when the logo is monochrome, its contrast with the
     * backdrop behind it (whose relative luminance is [backdropLevel], 0 black to 1 white) is
     * below [SHADOW_BELOW_CONTRAST], and inverting would make it better. So a light logo on a
     * light backdrop turns dark, and a dark logo on a dark backdrop turns light. Otherwise none
     */
    fun filterFor(
        tone: LogoTone?,
        backdropLevel: Float?,
    ): ColorFilter? {
        if (tone == null || !tone.monochrome || backdropLevel == null) return null
        val back = backdropLevel.toDouble()
        val now = contrastRatio(tone.luminance.toDouble().pow(2.2), back)
        val inverted = contrastRatio((1.0 - tone.luminance).toDouble().pow(2.2), back)
        return if (now < SHADOW_BELOW_CONTRAST && inverted > now) invertFilter else null
    }

    private fun contrastRatio(
        a: Double,
        b: Double,
    ): Double = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)

    fun analyse(bitmap: Bitmap): LogoTone? {
        val width = bitmap.width
        val height = bitmap.height
        if (width == 0 || height == 0) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var solid = 0
        var grey = 0
        var lumSum = 0.0
        for (pixel in pixels) {
            if ((pixel ushr 24) < SOLID_ALPHA) continue
            solid++
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            if (maxOf(r, g, b) - minOf(r, g, b) <= GREY_MAX_CHROMA) grey++
            lumSum += 0.299 * r + 0.587 * g + 0.114 * b
        }
        if (solid == 0) return null
        return LogoTone(
            monochrome = grey >= solid * GREY_MIN_SHARE,
            luminance = (lumSum / solid / 255.0).toFloat(),
        )
    }
}

/**
 * A Coil [Transformation] that leaves the image as it is, but works out its [LogoTone] and
 * stores it in [LogoContrast] under [url]. Coil runs transformations on a software bitmap, so the
 * pixels can be read here, which they can't always be once the image is shown
 */
class LogoToneTransformation(
    private val url: String,
) : Transformation() {
    override val cacheKey: String
        get() = "LogoToneTransformation"

    override suspend fun transform(
        input: Bitmap,
        size: Size,
    ): Bitmap {
        if (LogoContrast.get(url) == null) {
            LogoContrast.analyse(input)?.let { LogoContrast.put(url, it) }
        }
        return input
    }
}

/**
 * A Coil [Transformation] that leaves a card picture as it is, but works out how light its
 * bottom left corner is and stores that in [LogoContrast] under [url], so the logo drawn there
 * can be inverted when it would disappear
 */
class CornerLightTransformation(
    private val url: String,
    // Stored under this key (the address by default), measured in this part of the picture
    private val key: String = url,
    private val area: List<Float> = LogoContrast.CARD_LOGO_AREA,
) : Transformation() {
    override val cacheKey: String
        get() = "CornerLightTransformation_$area"

    override suspend fun transform(
        input: Bitmap,
        size: Size,
    ): Bitmap {
        if (!LogoContrast.hasCorner(key) && input.width > 0 && input.height > 0) LogoContrast.putCorner(key, input, area)
        return input
    }
}
