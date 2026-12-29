package com.github.damontecres.wholphin.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The same cases as test_what_a_picture_stands_on in media-image-matcher
class BackdropFillTest {
    private val width = 480
    private val height = 270
    private val sky = colour(200, 170, 150)

    private fun colour(
        red: Int,
        green: Int,
        blue: Int,
    ) = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    private fun grey(level: Int) = colour(level, level, level)

    private fun IntArray.paint(
        rows: IntRange,
        columns: IntRange,
        colour: Int,
    ): IntArray {
        for (y in rows) for (x in columns) this[y * width + x] = colour
        return this
    }

    private fun picture() =
        IntArray(width * height) { sky }
            .paint(50..199, 200..399, grey(10))
            // Lines all the way across, and somebody who stands on the edge
            .paint(40..49, 0..479, grey(90))
            .paint(230..239, 0..479, grey(90))
            .paint(200..269, 250..349, grey(30))

    private fun fill(
        pixels: IntArray,
        middle: Boolean = false,
        rule: FillRule = FillRule(),
    ) = fillColour(pixels, width, height, rule, 40f, middle)

    @Test
    fun `lines and people cut off along the bottom or one other side don't matter`() {
        val image = picture()
        assertEquals(sky, fill(image))
        image.paint(200..269, 40..439, grey(30))
        assertEquals(sky, fill(image))
        image.paint(100..269, 440..479, grey(30))
        assertEquals(sky, fill(image))
        // In the middle of the screen both sides have to be that colour
        assertNull(fill(image, middle = true))
        image.paint(0..69, 40..439, grey(30))
        assertNull(fill(image))
        image.paint(0..269, 440..479, sky)
        assertEquals(sky, fill(image))
        assertEquals(sky, fill(image, middle = true))
    }

    @Test
    fun `a share above 1 turns it off`() {
        assertNull(fill(picture(), rule = FillRule(share = 1.1f)))
    }

    @Test
    fun `colours that shift, two colours and dark ones are not filled`() {
        val fog =
            IntArray(width * height) { index ->
                val y = index / width
                grey(230 - (kotlin.math.abs(-1f + 2f * y / (height - 1)) * 40).toInt())
            }
        assertNull(fill(fog))
        assertNull(fill(picture().paint(135..269, 0..479, colour(60, 90, 60))))
        assertNull(fill(IntArray(width * height) { grey(20) }))
    }
}
