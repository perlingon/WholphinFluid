package com.github.damontecres.wholphin.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.util.LocalClock

/**
 * A page in the top menu: Start, a library, Favorites…
 */
class TopMenuPage(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/**
 * The main menu along the top of the screen, hidden until focused. It's laid out above the page,
 * so pressing up once the page has reached its top moves focus here, and the rest of the UI moves
 * down out of its way (see [reveal]).
 *
 * Search sits at the start (it opens the search side panel, see
 * [com.github.damontecres.wholphin.ui.search.SearchPanel]), the pages in the middle, the clock and
 * Settings at the end. The pages have no submenus. Left and right stay within the menu; down goes
 * back into the page
 *
 * @param reveal how far the menu is shown, from 0 (hidden) to 1
 * @param selectedFocusRequester the current page's item, which takes focus on entering the menu
 * @param searchFocusRequester the search item, which takes focus again when the search panel closes
 */
@Composable
fun TopMenu(
    reveal: Float,
    pages: List<TopMenuPage>,
    showClock: Boolean,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    selectedFocusRequester: FocusRequester,
    searchFocusRequester: FocusRequester,
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val margin = FluidLayout.leftMargin()
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .onFocusChanged { onFocusChange(it.hasFocus) }
                .focusProperties {
                    onEnter = {
                        // Coming up from the page lands on the current page's item
                        if (requestedFocusDirection == FocusDirection.Up) {
                            selectedFocusRequester.tryRequestFocus()
                        }
                    }
                    onExit = {
                        // Only down leaves the menu (and moving focus on purpose, eg into the
                        // search panel), so left and right stay within it
                        if (requestedFocusDirection == FocusDirection.Left ||
                            requestedFocusDirection == FocusDirection.Right ||
                            requestedFocusDirection == FocusDirection.Up
                        ) {
                            cancelFocusChange()
                        }
                    }
                }.focusGroup()
                .graphicsLayer {
                    // Slides down from above the screen as it's revealed
                    alpha = reveal
                    translationY = (reveal - 1f) * size.height
                }.padding(start = margin, end = margin, top = Spacing.lg, bottom = Spacing.sm),
    ) {
        TopMenuItem(
            text = stringResource(R.string.search),
            selected = false,
            showBackChevron = true,
            onClick = onSearch,
            modifier =
                Modifier
                    .align(Alignment.CenterStart)
                    .focusRequester(searchFocusRequester),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.Center),
        ) {
            pages.forEach { page ->
                TopMenuItem(
                    text = page.label,
                    selected = page.selected,
                    showUnderline = true,
                    onClick = page.onClick,
                    modifier = Modifier.ifElse(page.selected, Modifier.focusRequester(selectedFocusRequester)),
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            if (showClock) {
                val timeString by LocalClock.current.timeString
                Text(
                    text = timeString,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            TopMenuItem(
                text = stringResource(R.string.settings),
                selected = false,
                onClick = onSettings,
            )
        }
    }
}

/**
 * An item in the top menu: text only. The current page's item is bold and underlined; focus
 * shows as the theme's focus colour (see [navItemColor])
 */
@Composable
private fun TopMenuItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showUnderline: Boolean = false,
    showBackChevron: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val color = navItemColor(selected = selected, focused = focused, drawerOpen = true)
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                pressedContainerColor = Color.Transparent,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier,
    ) {
        // The underline is as wide as the item, text and padding
        Layout(
            content = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                ) {
                    if (showBackChevron) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = color,
                            modifier =
                                Modifier
                                    .size(TopMenuChevronSize)
                                    .rotate(180f),
                        )
                    }
                    Text(
                        text = text,
                        color = color,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .height(TopMenuUnderlineHeight)
                            .ifElse(
                                showUnderline && selected,
                                Modifier.background(color),
                            ),
                )
            },
        ) { measurables, constraints ->
            val label = measurables[0].measure(constraints)
            val line =
                measurables[1].measure(
                    constraints.copy(minWidth = label.width, maxWidth = label.width),
                )
            val gap = TopMenuUnderlineGap.roundToPx()
            layout(label.width, label.height + gap + line.height) {
                label.place(0, 0)
                line.place(0, label.height + gap)
            }
        }
    }
}

private val TopMenuChevronSize = 16.dp
private val TopMenuUnderlineHeight = 2.dp
private val TopMenuUnderlineGap = Spacing.xs
