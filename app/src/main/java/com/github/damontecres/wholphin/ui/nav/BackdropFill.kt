package com.github.damontecres.wholphin.ui.nav

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * When a picture counts as standing on one colour (`flat_edge` in the recipe): at least [share] of
 * its left side and of its top or right side is within [tolerance] of that colour, and so many of
 * its 16 stretches are within [even] on the whole. A [share] above 1 turns it off
 */
internal data class FillRule(
    val share: Float = 0.7f,
    val tolerance: Float = 24f,
    val even: Float = 12f,
)

private const val STRETCHES = 16

/**
 * What a picture stands on, when that is one colour (as 0xAARRGGBB), else null. The server's
 * background is then only that colour, in place of the theme, the glow and the tiles, and so is
 * the one baked here. Lines may cross the edges, and people may be cut off by the bottom and by the
 * top or the right side. A dark colour is left to the theme and the glow.
 *
 * The same rule as fill_colour in backdrop_mask/background.py of media-image-matcher.
 *
 * @param pixels the picture as it is shown (mirrored and moved), row by row
 * @param middle it has the screen on both sides of it, so both have to be that colour
 */
internal fun fillColour(
    pixels: IntArray,
    width: Int,
    height: Int,
    rule: FillRule,
    darkLevel: Float,
    middle: Boolean = false,
): Int? {
    val strip = max((width * 0.01f).roundToInt(), 1).coerceAtMost(min(width, height))
    // The left and right sides row by row, the top column by column, so that each stretch of a
    // side is a piece of its length
    val left = IntArray(height * strip) { pixels[(it / strip) * width + it % strip] }
    val right = IntArray(height * strip) { pixels[(it / strip) * width + width - strip + it % strip] }
    val top = IntArray(width * strip) { pixels[(it % strip) * width + it / strip] }

    val reference = median(if (middle) left + right else left)

    fun isNear(pixel: Int) = (0..2).all { abs(channel(pixel, it) - reference[it]) <= rule.tolerance }

    // The share of the side that is near the colour, by its pixels and by its stretches
    fun share(side: IntArray): Float {
        val near = side.count(::isNear).toFloat() / side.size
        // As even in length as can be, the first ones one longer
        val length = side.size / STRETCHES
        val longer = side.size % STRETCHES
        var from = 0
        var even = 0
        repeat(STRETCHES) { index ->
            val to = from + length + if (index < longer) 1 else 0
            if (to > from) {
                val middleColour = median(side.copyOfRange(from, to))
                if ((0..2).all { abs(middleColour[it] - reference[it]) <= rule.even }) even++
            }
            from = to
        }
        return min(near, even.toFloat() / STRETCHES)
    }

    val enough = min(share(left), if (middle) share(right) else max(share(top), share(right)))
    if (enough < rule.share) return null
    val near = left.filter(::isNear)
    if (near.isEmpty()) return null
    val (red, green, blue) = (0..2).map { c -> near.sumOf { channel(it, c) }.toDouble() / near.size }
    if (0.299 * red + 0.587 * green + 0.114 * blue <= darkLevel) return null
    return (0xFF shl 24) or (red.roundToInt() shl 16) or (green.roundToInt() shl 8) or blue.roundToInt()
}

// Red, green or blue (0, 1, 2) of a pixel
private fun channel(
    pixel: Int,
    index: Int,
): Int = (pixel shr (16 - 8 * index)) and 0xFF

// The median of each channel; between the two in the middle when their number is even
private fun median(pixels: IntArray): FloatArray =
    FloatArray(3) { c ->
        val values = IntArray(pixels.size) { channel(pixels[it], c) }.also { it.sort() }
        (values[(values.size - 1) / 2] + values[values.size / 2]) / 2f
    }
