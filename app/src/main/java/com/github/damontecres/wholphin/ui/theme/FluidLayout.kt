package com.github.damontecres.wholphin.ui.theme

import android.content.res.Configuration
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
    private fun extraWidth(): Dp = extraWidth(LocalConfiguration.current)

    private fun extraWidth(configuration: Configuration): Dp {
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
    fun rightMargin(): Dp = rightMargin(LocalConfiguration.current)

    /**
     * Whether there is a gap between the backdrop image and the right edge of the screen, for code
     * outside of composition. Without one the image reaches the edge or goes past it
     */
    fun hasRightMargin(configuration: Configuration): Boolean = rightMargin(configuration) > 0.dp

    private fun rightMargin(configuration: Configuration): Dp {
        val vw = configuration.screenWidthDp.dp
        val rightShare = 0.2f
        val rightMin = vw * -0.6f
        val rightMax = vw * 0.33f
        val pushRight = vw * 0.04f
        return (extraWidth(configuration) * rightShare - pushRight).coerceIn(rightMin, rightMax)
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

    // Tuning value: the current row's backdrop image as a share of the usual width. In Figma
    // (Startsida boards, 2026-12-25) it is 674 dp of 734 on 16:9 and 688 of 734 on 21:9
    private const val SMALL_BACKDROP_SHARE = 0.93f

    // Where a screen sits between 16:9 and 21:9: 0 = 16:9 (or narrower), 1 = 21:9 (or wider).
    // Rules that change with the screen's shape blend between their 16:9 and 21:9 values with this
    @Composable
    fun wideShare(): Float {
        val configuration = LocalConfiguration.current
        val aspect = configuration.screenWidthDp.toFloat() / configuration.screenHeightDp
        val sixteenNine = 16f / 9f
        val twentyOneNine = 21f / 9f
        return ((aspect - sixteenNine) / (twentyOneNine - sixteenNine)).coerceIn(0f, 1f)
    }

    /**
     * Extra height of the carousel pages' header (logo, details and plot) on narrower screens. The
     * carousel sits lower on 16:9 and the header gets the room: from Figma, the first row's cards
     * start 32 dp lower on 16:9 than on 21:9, and 28 dp lower once the row has moved up. Tuning
     * value: the extra at 16:9, fading out towards 21:9
     */
    @Composable
    fun headerExtraHeight(): Dp = 32.dp * (1f - wideShare())

    /**
     * Width of the sharp backdrop image: clamp(min, target, max), with the target tied to the
     * screen's height and min/max shares of the screen width. The home page's current row shows a
     * smaller image.
     *
     * The movie page keeps its own rule (a wider image, see [wide]). The carousels follow Figma:
     * the image is about the same size in dp on 16:9 and 21:9 (734 dp, about 1.36 x the height),
     * so on 16:9 it takes a larger share of the width than before (was 576 dp, now up to 78 %)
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
        if (wide) {
            // The movie page allows a wider image than the rest of the app
            return (vh * 1.6f).coerceIn(widthMin, vw * 0.72f)
        }
        // Tuning values: target as a share of the screen's height, and the cap as a share of its width
        val carouselHeightShare = 1.36f
        val carouselWidthMax = 0.78f
        val width = (vh * carouselHeightShare).coerceIn(widthMin, vw * carouselWidthMax)
        return if (small) width * SMALL_BACKDROP_SHARE else width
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
