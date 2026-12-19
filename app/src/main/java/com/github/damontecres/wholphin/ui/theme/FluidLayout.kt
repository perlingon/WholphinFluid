package com.github.damontecres.wholphin.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.damontecres.wholphin.ui.nav.CollapsedDrawerItemWidth

/**
 * Set to give headlines and rows a fixed indent instead of the screen's left margin, such as in a
 * panel that doesn't start at the screen's left edge
 */
val LocalHeadlineInset = compositionLocalOf<Dp?> { null }

/**
 * Side margins that adapt to the shape of the screen.
 *
 * They are taken from the width a screen has beyond a 16:9 shape. A 16:9 screen has none, so it
 * gets no margins and looks as it always did; a wider screen shares its extra width out between
 * the left margin, the right margin and the content in between.
 *
 * Headlines (page titles and descriptions, and the titles of card rows) start at the left margin.
 * The backdrop image ends at the right margin. Card rows ignore both and scroll across the full
 * width of the screen.
 */

object FluidLayout {
    // Width beyond a 16:9 shape; vw is the screen width and vh the screen height
    @Composable
    private fun extraWidth(): Dp {
        val configuration = LocalConfiguration.current
        val vw = configuration.screenWidthDp.dp
        val vh = configuration.screenHeightDp.dp
        return (vw - vh * (16f / 9f)).coerceAtLeast(0.dp)
    }

    /**
     * Width of a 16:9 video at the screen's height (vh * 16/9), capped at the screen width. On an
     * ultrawide screen this keeps the player's seek bar and controls over the picture, e.g. at most
     * 2858 px wide on a 3840x1608 screen
     */
    @Composable
    fun videoWidth(): Dp {
        val configuration = LocalConfiguration.current
        val vw = configuration.screenWidthDp.dp
        val vh = configuration.screenHeightDp.dp
        return minOf(vw, vh * (16f / 9f))
    }

    /**
     * Width of the picture of the video that is playing: like [videoWidth], but an ultrawide video
     * (wider than 16:9) gets its own, wider width, up to the full screen
     *
     * @param videoAspectRatio width / height of the playing video, null if not known yet
     */
    @Composable
    fun playingVideoWidth(videoAspectRatio: Float?): Dp {
        val configuration = LocalConfiguration.current
        val vw = configuration.screenWidthDp.dp
        val vh = configuration.screenHeightDp.dp
        val aspectRatio = maxOf(16f / 9f, videoAspectRatio ?: 0f)
        return minOf(vw, vh * aspectRatio)
    }

    /**
     * Gap between the left edge of the screen and the headlines: clamp(min, target, max), where
     * the target is a share of the extra width and min/max are shares of the screen width
     */
    @Composable
    fun leftMargin(): Dp {
        val vw = LocalConfiguration.current.screenWidthDp.dp
        val leftShare = 0.3f
        val leftMin = vw * 0.045f
        val leftMax = vw * 0.2f
        return (extraWidth() * leftShare).coerceIn(leftMin, leftMax)
    }

    /**
     * Gap between the backdrop image and the right edge of the screen, worked out the same way
     */
    @Composable
    fun rightMargin(): Dp {
        val vw = LocalConfiguration.current.screenWidthDp.dp
        val rightShare = 0.2f
        val rightMin = vw * -0.6f
        val rightMax = vw * 0.33f
        val pushRight = vw * 0.04f
        return (extraWidth() * rightShare - pushRight).coerceIn(rightMin, rightMax)
    }

    /**
     * How far headlines are indented within a page. Pages already start just clear of the nav
     * drawer, so this is the left margin less that, and never less than the app's usual small
     * indent
     */
    @Composable
    fun headlineInset(): Dp =
        LocalHeadlineInset.current
            ?: (leftMargin() - (CollapsedDrawerItemWidth + 8.dp)).coerceAtLeast(8.dp)

    /**
     * Where the first card of a row starts: level with the headlines, or at the row's own usual
     * indent if that is further in. Only the starting point moves; rows still scroll across the
     * full width
     */
    @Composable
    fun rowStart(usual: Dp): Dp = maxOf(usual, headlineInset())

    /** True while a page that wants the wider backdrop image is shown (see backdropImageWidth) */
    var wideBackdrop by mutableStateOf(false)

    /** True while a card of the home page's current row has focus (see backdropImageWidth) */
    var smallBackdrop by mutableStateOf(false)

    // Tuning value: the current row's backdrop image as a share of the usual width
    private const val SMALL_BACKDROP_SHARE = 0.8f

    /**
     * Width of the sharp backdrop image: clamp(min, target, max), with the target tied to the
     * screen's height and min/max shares of the screen width. The home page's current row shows a
     * smaller image
     */
    @Composable
    fun backdropImageWidth(
        wide: Boolean = wideBackdrop,
        small: Boolean = smallBackdrop,
    ): Dp {
        val configuration = LocalConfiguration.current
        val vw = configuration.screenWidthDp.dp
        val vh = configuration.screenHeightDp.dp
        val widthMin = vw * 0.3f
        val widthTarget = vh * 1.6f
        // The movie page allows a wider image than the rest of the app (home, libraries)
        val widthMax = vw * if (wide) 0.72f else 0.6f
        val width = widthTarget.coerceIn(widthMin, widthMax)
        return if (small && !wide) width * SMALL_BACKDROP_SHARE else width
    }

    /**
     * Height of the sharp backdrop image: its width at 16:9, as drawn in Backdrop
     */
    @Composable
    fun backdropImageHeight(): Dp {
        val vh = LocalConfiguration.current.screenHeightDp.dp
        return (backdropImageWidth() / (16f / 9f)).coerceAtMost(vh * 1.8f)
    }

    /**
     * Width of the headline block (title, details and description on the home screen). It runs
     * from the left margin to where the backdrop image starts, reaching a little way into the
     * image because the image's left side is faded out. Kept within a min and max so the text
     * never gets too narrow to read or too long per line
     */
    @Composable
    fun headlineWidth(): Dp {
        val vw = LocalConfiguration.current.screenWidthDp.dp
        // How far into the image the text may run, as a share of the image's width
        val reachIntoImage = 0.15f
        val widthMin = vw * 0.3f
        val widthMax = vw * 0.45f
        // Always the carousels' image width, so the text is as wide on the movie page as there
        val imageWidth = backdropImageWidth(wide = false, small = false)
        val imageStart = vw - rightMargin() - imageWidth
        val target = imageStart + imageWidth * reachIntoImage - leftMargin()
        return target.coerceIn(widthMin, widthMax)
    }

    /**
     * Max width of the short plot, the same in the carousels and on the movie page: a share of the
     * headline block, so the lines stay short enough to read comfortably
     */
    @Composable
    fun plotWidth(): Dp {
        // Tuning value: the share of the headline block's width
        val plotWidthShare = 0.85f
        return headlineWidth() * plotWidthShare
    }
}
