package com.github.damontecres.wholphin.util

import android.text.Layout
import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class SubtitleCueFilterTest {
    private fun cue(
        text: String,
        line: Float,
    ) = Cue
        .Builder()
        .setText(text)
        .setTextAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLine(line, Cue.LINE_TYPE_FRACTION)
        .setPosition(.08f)
        .build()

    private fun List<Cue>.filtered() = stripEmbeddedFormatting(colors = false, styles = false)

    @Test
    fun cuesWithTheSamePlacementAreStacked() {
        val result = listOf(cue("first", .92f), cue("top", .5f), cue("second", .92f)).filtered()

        assertEquals(listOf("first\nsecond", "top"), result.map { it.text.toString() })
        assertEquals(.92f, result.first().line)
        assertEquals(.08f, result.first().position)
    }

    @Test
    fun repeatedTextIsShownOnce() {
        val result = listOf(cue("sign", .5f), cue("sign", .5f)).filtered()

        assertEquals(listOf("sign"), result.map { it.text.toString() })
    }

    @Test
    fun unpositionedLinesAreStacked() {
        val cues = listOf("first", "second").map { Cue.Builder().setText(it).build() }

        assertEquals(listOf("first\nsecond"), cues.filtered().map { it.text.toString() })
    }

    @Test
    fun ignoringStylesJoinsPositionedAndUnpositionedLines() {
        val cues = listOf(cue("first", .5f), Cue.Builder().setText("second").build())

        val result = cues.stripEmbeddedFormatting(colors = false, styles = true)

        assertEquals(listOf("first\nsecond"), result.map { it.text.toString() })
    }

    @Test
    fun cuesWithDifferentPlacementAreLeftAlone() {
        val cues = listOf(cue("top", .5f), cue("bottom", .92f))

        assertEquals(cues, cues.filtered())
    }
}
