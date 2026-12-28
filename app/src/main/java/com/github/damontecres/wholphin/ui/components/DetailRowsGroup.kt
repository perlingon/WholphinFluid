package com.github.damontecres.wholphin.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.github.damontecres.wholphin.ui.nav.CollapsedDrawerItemWidth
import com.github.damontecres.wholphin.ui.nav.GlowSpec
import com.github.damontecres.wholphin.ui.nav.LocalSidePanelOpen
import com.github.damontecres.wholphin.ui.theme.Spacing

/**
 * Whether the sharp backdrop image should be out of the way, faded out and moved up, because
 * focus is in the rows below a details page's buttons (see [DetailRowsGroup])
 */
object BackdropImageAway {
    // Away because focus is in the rows
    internal var focusAway by mutableStateOf(false)

    // Pages that keep the image away the whole time they are shown (see KeepBackdropImageAway)
    private var holds by mutableIntStateOf(0)

    val away: Boolean get() = focusAway || holds > 0

    internal fun hold() {
        holds++
    }

    internal fun release() {
        holds = (holds - 1).coerceAtLeast(0)
    }
}

/**
 * Keeps the sharp backdrop image away for as long as the calling page is shown, whatever has focus,
 * such as the Discover pages, whose front page sits on the row panel. Counted, so going from one such
 * page to the next keeps it away while the old page leaves
 */
@Composable
fun KeepBackdropImageAway() {
    DisposableEffect(Unit) {
        BackdropImageAway.hold()
        onDispose { BackdropImageAway.release() }
    }
}

/**
 * The backdrop's colour glows as drawn right now (see Backdrop), so the row panel can draw a darker
 * copy of them. Transparent when there are no glows
 */
object BackdropGlows {
    var primary by mutableStateOf(Color.Transparent)
        internal set
    var secondary by mutableStateOf(Color.Transparent)
        internal set
    var tertiary by mutableStateOf(Color.Transparent)
        internal set

    // Where the glows sit, and the colour under them, on the page shown
    internal var spec by mutableStateOf(GlowSpec())
    internal var base by mutableStateOf(Color.Unspecified)
}

// The padding the nav drawer gives every page (see NavDrawer), which the row panel reaches past
val PageStartPadding = CollapsedDrawerItemWidth + Spacing.sm
private val PageEndPadding = Spacing.md

/**
 * Lets a details page's list reach past the page's side padding to the edges of the screen, so the
 * row panel (see [DetailRowsGroup]) can run the full width. What sits in the list keeps its place
 * by using [pageSidePadding]
 */
fun Modifier.bleedToScreenEdges(): Modifier =
    layout { measurable, constraints ->
        val start = PageStartPadding.roundToPx()
        val extra = start + PageEndPadding.roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-start, 0) }
    }

/**
 * Runs on past the page's right padding to the screen's edge, for a row inside [pageSidePadding]
 * that should scroll out of the screen
 */
fun Modifier.bleedToScreenEnd(more: Dp = 0.dp): Modifier =
    layout { measurable, constraints ->
        val extra = (PageEndPadding + more).roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(0, 0) }
    }

/**
 * Puts back the page's side padding inside a list made with [bleedToScreenEdges]
 */
fun Modifier.pageSidePadding(): Modifier = padding(start = PageStartPadding, end = PageEndPadding)

/**
 * Like [pageSidePadding], but only on the left, for content that runs to the screen's right edge
 */
fun Modifier.pageStartPadding(): Modifier = padding(start = PageStartPadding)

/**
 * The rows below the buttons on a movie or series page, together on a see-through background
 * made from a darker copy of the backdrop's colours, the row panel. While focus is in them, the sharp backdrop image fades out and moves up.
 * It runs the full width of the screen when its list uses [bleedToScreenEdges]
 */
@Composable
fun DetailRowsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Tuning values, kept local so Live Edit picks them up
    // How much of the backdrop shows through the panel: 0 = none (solid), 1 = all of it
    val seeThrough = 1f
    // How much darker than the backdrop's colours the panel is: 0 = as bright, 1 = black
    val darken = 0f
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val baseColor = BackdropGlows.base.takeOrElse { MaterialTheme.colorScheme.background }
    // Where the panel is on the screen, so its glows line up with the backdrop's
    var positionOnScreen by remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(Unit) { onDispose { BackdropImageAway.focusAway = false } }
    // Focus going to the search or settings panel leaves the image away, as the page stays as it is
    val sidePanelOpen by rememberUpdatedState(LocalSidePanelOpen.current)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                // Reaches the bottom of the screen even when there are only a few rows
                .defaultMinSize(minHeight = screenHeight)
                .onGloballyPositioned { positionOnScreen = it.positionInRoot() },
    ) {
        // The backdrop's background, darker: the theme background and the three colour glows,
        // placed as on the screen (see drawGlowBackground)
        // Everything the drawing needs is worked out here, outside the drawing itself, so a
        // change to the tuning values above shows up straight away with Live Edit
        val factor = 1f - darken

        fun Color.darker() = copy(red = red * factor, green = green * factor, blue = blue * factor)
        val panelBase = baseColor.darker()
        val spec = BackdropGlows.spec
        val glows =
            listOf(
                BackdropGlows.secondary.darker() to Offset(spec.secondary.x, spec.secondary.y),
                BackdropGlows.primary.darker() to Offset(spec.primary.x, spec.primary.y),
                BackdropGlows.tertiary.darker() to Offset(spec.tertiary.x, spec.tertiary.y),
            ).filter { it.first.alpha > 0f }
        val panelAlpha = 1f - seeThrough
        Spacer(
            modifier =
                Modifier
                    .matchParentSize()
                    .graphicsLayer(alpha = panelAlpha)
                    .drawBehind {
                        val screenWidth = size.width.coerceAtLeast(1f)
                        val screenHeightPx = screenHeight.toPx()
                        val origin = -positionOnScreen
                        drawRect(panelBase)
                        glows.forEach { (color, corner) ->
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colors = listOf(color, Color.Transparent),
                                        center = origin + Offset(corner.x * screenWidth, corner.y * screenHeightPx),
                                        radius = (screenWidth * spec.radius).coerceAtLeast(1f),
                                    ),
                            )
                        }
                    },
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.hasFocus || !sidePanelOpen) BackdropImageAway.focusAway = it.hasFocus }
                    .padding(top = Spacing.lg, bottom = Spacing.xxl)
                    // The background runs the full width; the rows keep the page's side padding
                    .pageSidePadding(),
            content = content,
        )
    }
}
