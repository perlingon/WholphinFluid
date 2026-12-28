package com.github.damontecres.wholphin.util

import android.text.Layout
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi

/**
 * Removes formatting embedded in text subtitles (such as `<font color>` in SRT or SSA/ASS styles
 * rendered by ExoPlayer) so that the user's subtitle style is used instead.
 *
 * Line breaks are kept. Removing styles also:
 * - drops embedded font sizes (SSA/ASS `Fontsize`, which ExoPlayer turns into a fractional cue text
 *   size), so the font size setting applies just as it does for SRT
 * - lays out positioned text cues like SRT, see [mergePositionedLines]
 *
 * With or without removing anything, text cues that would be drawn on top of each other are
 * stacked, see [stackOverlapping]
 */
@OptIn(UnstableApi::class)
fun List<Cue>.stripEmbeddedFormatting(
    colors: Boolean,
    styles: Boolean,
): List<Cue> {
    if (!colors && !styles) return stackOverlapping()
    val stripped = map { it.stripEmbeddedFormatting(colors, styles) }
    return (if (styles) stripped.mergePositionedLines() else stripped).stackOverlapping()
}

/**
 * Joins text cues that have exactly the same placement into one cue, a line each, since media3
 * draws every cue on its own and they would end up on top of each other.
 *
 * This happens with SubRip files converted from positioned SSA/ASS: each line of a subtitle is its
 * own entry with only an `{\an}` tag left, so all lines with the same tag share one position.
 * Lines keep the order of the file, and a repeated text is shown once.
 */
@OptIn(UnstableApi::class)
private fun List<Cue>.stackOverlapping(): List<Cue> {
    if (size < 2) return this
    return groupBy { cue -> cue.placement() ?: cue }
        .values
        .map { cues ->
            if (cues.size == 1) {
                cues.first()
            } else {
                val text = SpannableStringBuilder()
                cues.distinctBy { it.text.toString() }.forEachIndexed { index, cue ->
                    if (index > 0) text.append('\n')
                    text.append(cue.text)
                }
                cues
                    .first()
                    .buildUpon()
                    .setText(text)
                    .build()
            }
        }
}

/** Everything that decides where a text cue is drawn, or null for image cues */
@OptIn(UnstableApi::class)
private fun Cue.placement(): List<Any?>? =
    if (bitmap != null || text == null) {
        null
    } else {
        listOf(
            line,
            lineType,
            lineAnchor,
            position,
            positionAnchor,
            size,
            // No alignment is drawn centred
            textAlignment ?: Layout.Alignment.ALIGN_CENTER,
            verticalType,
        )
    }

@OptIn(UnstableApi::class)
private fun Cue.stripEmbeddedFormatting(
    colors: Boolean,
    styles: Boolean,
): Cue {
    val text = text
    if (bitmap != null || text == null) return this
    val builder = buildUpon()
    if (colors) {
        builder.clearWindowColor()
    }
    if (styles) {
        builder.setTextSize(Cue.DIMEN_UNSET, Cue.TYPE_UNSET)
    }
    if (text is Spanned) {
        val stripped = SpannableString(text)
        stripped.getSpans(0, stripped.length, Any::class.java).forEach { span ->
            val remove =
                when (span) {
                    is ForegroundColorSpan, is BackgroundColorSpan -> colors

                    is StyleSpan, is UnderlineSpan, is StrikethroughSpan, is TypefaceSpan,
                    is AbsoluteSizeSpan, is RelativeSizeSpan,
                    -> styles

                    else -> false
                }
            if (remove) stripped.removeSpan(span)
        }
        builder.setText(stripped)
    }
    return builder.build()
}

/**
 * Lays out text cues that carry an explicit line position (SSA/ASS `\pos` or alignment, WebVTT
 * `line`) the way SRT cues are laid out.
 *
 * SSA/ASS files converted from image subtitles often put each line of a subtitle in its own event,
 * left-anchored at an x and y tuned for the original font. With another font and size those lines
 * no longer look centred, and the gap between them comes from the file rather than the font.
 *
 * Cues showing at the same time are split into the lower and upper half of the screen. Each half
 * becomes one centred cue with its lines joined in top-to-bottom order, so they share one centre
 * and the normal line spacing. Text cues without any position count as the lowest of the lower
 * half, since that is where they are drawn. The lower cue is placed by the bottom margin setting like SRT; the
 * upper cue keeps the line of its topmost line.
 */
@OptIn(UnstableApi::class)
private fun List<Cue>.mergePositionedLines(): List<Cue> {
    if (none { it.isPositionedText() }) return this
    val (text, others) = partition { it.isPositionedText() || it.isUnpositionedText() }
    val (bottom, top) = text.partition { it.isUnpositionedText() || it.line >= 0.5f }
    return others + listOfNotNull(top.joinLines(bottom = false), bottom.joinLines(bottom = true))
}

@OptIn(UnstableApi::class)
private fun Cue.isPositionedText(): Boolean =
    bitmap == null &&
        text != null &&
        lineType == Cue.LINE_TYPE_FRACTION &&
        line != Cue.DIMEN_UNSET &&
        verticalType == Cue.TYPE_UNSET

@OptIn(UnstableApi::class)
private fun Cue.isUnpositionedText(): Boolean =
    bitmap == null &&
        text != null &&
        line == Cue.DIMEN_UNSET &&
        position == Cue.DIMEN_UNSET &&
        verticalType == Cue.TYPE_UNSET

@OptIn(UnstableApi::class)
private fun List<Cue>.joinLines(bottom: Boolean): Cue? {
    if (isEmpty()) return null
    val lines = sortedBy { if (it.line == Cue.DIMEN_UNSET) 1f else it.line }
    val text = SpannableStringBuilder()
    lines.forEachIndexed { index, cue ->
        if (index > 0) text.append('\n')
        text.append(cue.text)
    }
    val builder =
        lines
            .first()
            .buildUpon()
            .setText(text)
            .setTextAlignment(Layout.Alignment.ALIGN_CENTER)
            .setPosition(Cue.DIMEN_UNSET)
            .setPositionAnchor(Cue.TYPE_UNSET)
            .setSize(Cue.DIMEN_UNSET)
            .setZIndex(lines.maxOf { it.zIndex })
    if (bottom) {
        builder
            .setLine(Cue.DIMEN_UNSET, Cue.TYPE_UNSET)
            .setLineAnchor(Cue.TYPE_UNSET)
    }
    return builder.build()
}
