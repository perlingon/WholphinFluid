package com.github.damontecres.wholphin.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.damontecres.wholphin.ui.nav.BackdropLayout
import com.github.damontecres.wholphin.ui.nav.BackdropLayouts
import com.github.damontecres.wholphin.ui.nav.BackdropPlace
import com.github.damontecres.wholphin.ui.nav.BackdropRecipe
import com.github.damontecres.wholphin.ui.nav.BackdropSize
import com.github.damontecres.wholphin.ui.nav.CollapsedDrawerItemWidth
import com.github.damontecres.wholphin.ui.nav.MaskRequest
import com.github.damontecres.wholphin.ui.nav.PageMask
import com.github.damontecres.wholphin.ui.nav.rememberBackdropRecipe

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
     * Gap between the backdrop image and the right edge of the screen on the page being shown (see
     * [backdropPlace])
     */
    @Composable
    fun rightMargin(size: BackdropSize = BackdropSize.current()): Dp = backdropPlace(size).right

    private fun layouts(context: Context): BackdropLayouts =
        BackdropRecipe.get(context.applicationContext)?.layouts ?: BackdropLayouts.DEFAULT

    /** The finished pictures to ask the server for on the page of [size], best first */
    internal fun maskRequests(
        context: Context,
        size: BackdropSize,
    ): List<MaskRequest> {
        val configuration = context.resources.configuration
        val layouts = layouts(context)
        return layouts
            .of(size)
            .maskRequests(configuration.screenWidthDp.dp, configuration.screenHeightDp.dp, layouts.nameOf(size))
    }

    /** The same for the screensaver; empty when it shows the original picture */
    internal fun screensaverMaskRequests(context: Context): List<MaskRequest> {
        val configuration = context.resources.configuration
        return layouts(context).screensaver.maskRequests(
            configuration.screenWidthDp.dp,
            configuration.screenHeightDp.dp,
            BackdropLayouts.SCREENSAVER,
        )
    }

    /** Where the screensaver's picture lies, before the server's offset moves it */
    internal fun screensaverPlace(context: Context): BackdropPlace {
        val configuration = context.resources.configuration
        return layouts(context).screensaver.place(configuration.screenWidthDp.dp, configuration.screenHeightDp.dp)
    }

    /** The screensaver's layout (placement center), see [BackdropLayouts.screensaver] */
    @Composable
    internal fun screensaverLayout(): BackdropLayout = (rememberBackdropRecipe()?.layouts ?: BackdropLayouts.DEFAULT).screensaver

    /**
     * Where the sharp backdrop image lies on the page of [size]: from the layouts in the backdrop
     * recipe (the server's, else the copy bundled with the app), else today's values in
     * [BackdropLayout]
     */
    @Composable
    internal fun backdropPlace(size: BackdropSize = BackdropSize.current()): BackdropPlace {
        val configuration = LocalConfiguration.current
        val layouts = rememberBackdropRecipe()?.layouts ?: BackdropLayouts.DEFAULT
        return layouts.of(size).place(configuration.screenWidthDp.dp, configuration.screenHeightDp.dp)
    }

    /** The same as [backdropPlace], outside of composition */
    internal fun backdropPlace(
        context: Context,
        size: BackdropSize,
    ): BackdropPlace {
        val configuration = context.resources.configuration
        return layouts(context).of(size).place(configuration.screenWidthDp.dp, configuration.screenHeightDp.dp)
    }

    /** The page's own fade over the image, from its layout (see [BackdropLayout.mask]) */
    @Composable
    internal fun backdropPageMask(size: BackdropSize = BackdropSize.current()): PageMask =
        (rememberBackdropRecipe()?.layouts ?: BackdropLayouts.DEFAULT).of(size).mask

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

    /** True while a series page is shown (see backdropImageWidth) */
    var seriesBackdrop by mutableStateOf(false)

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
     * Width of the sharp backdrop image on the page of [size] (see [backdropPlace]). The movie page
     * has a wider image and the home page's current row a smaller one. The carousels follow Figma:
     * the image is about the same size in dp on 16:9 and 21:9 (734 dp, about 1.36 x the height)
     */
    @Composable
    fun backdropImageWidth(size: BackdropSize = BackdropSize.current()): Dp = backdropPlace(size).width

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
        // Always the library's image, so the text is as wide on the movie page as there
        val library = backdropPlace(BackdropSize.USUAL)
        val imageWidth = library.width
        val imageStart = vw - library.right - imageWidth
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
