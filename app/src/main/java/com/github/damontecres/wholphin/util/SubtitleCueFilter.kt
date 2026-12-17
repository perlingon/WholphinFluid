package com.github.damontecres.wholphin.util

import android.text.SpannableString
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
import kotlin.math.abs

/**
 * Removes formatting embedded in text subtitles (such as `<font color>` in SRT or SSA/ASS styles
 * rendered by ExoPlayer) so that the user's subtitle style is used instead.
 *
 * Explicit positions and line breaks are kept. Removing styles also drops embedded font sizes (SSA/ASS
 * `Fontsize`, which ExoPlayer turns into a fractional cue text size) and ExoPlayer's default
 * SSA/ASS bottom placement, so the user's font size and bottom margin settings apply just as they
 * do for SRT. Cues with an explicit position keep it.
 */
@OptIn(UnstableApi::class)
fun List<Cue>.stripEmbeddedFormatting(
    colors: Boolean,
    styles: Boolean,
): List<Cue> {
    if (!colors && !styles) return this
    return map { it.stripEmbeddedFormatting(colors, styles) }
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
        if (isSsaDefaultBottomPlacement()) {
            // Let the bottom margin setting place the cue, the same way as SRT
            builder
                .setLine(Cue.DIMEN_UNSET, Cue.TYPE_UNSET)
                .setLineAnchor(Cue.TYPE_UNSET)
                .setPosition(Cue.DIMEN_UNSET)
                .setPositionAnchor(Cue.TYPE_UNSET)
        }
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
 * ExoPlayer's SSA/ASS parser places cues without an explicit `\pos` at a fixed 5% above the bottom
 * of the video (line 0.95, bottom-centre alignment), which ignores the bottom margin setting that
 * SRT cues follow.
 */
@OptIn(UnstableApi::class)
private fun Cue.isSsaDefaultBottomPlacement(): Boolean =
    lineType == Cue.LINE_TYPE_FRACTION &&
        lineAnchor == Cue.ANCHOR_TYPE_END &&
        abs(line - SSA_DEFAULT_BOTTOM_LINE) < 0.001f &&
        (position == Cue.DIMEN_UNSET || abs(position - 0.5f) < 0.001f)

private const val SSA_DEFAULT_BOTTOM_LINE = 0.95f
