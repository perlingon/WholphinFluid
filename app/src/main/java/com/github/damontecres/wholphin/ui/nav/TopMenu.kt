package com.github.damontecres.wholphin.ui.nav

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.components.NavButton
import com.github.damontecres.wholphin.ui.components.NavButtonAlpha
import com.github.damontecres.wholphin.ui.components.NavButtonSelectedAlpha
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus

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
 * [com.github.damontecres.wholphin.ui.search.SearchPanel]) with a round Start (home) button after
 * it, the navigation menu's items from the settings in the middle, styled like the home page's page
 * navigation, and Settings at the end. The pages have no submenus. Left and right stay within the
 * menu; down goes back into the page
 *
 * @param reveal how far the menu is shown, from 0 (hidden) to 1
 * @param selectedFocusRequester the current page's item, which takes focus on entering the menu
 * @param searchFocusRequester the search item, which takes focus again when the search panel closes
 * @param settingsFocusRequester the settings item, which takes focus again when the settings close
 */
@Composable
fun TopMenu(
    reveal: Float,
    pages: List<TopMenuPage>,
    homeSelected: Boolean,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    selectedFocusRequester: FocusRequester,
    searchFocusRequester: FocusRequester,
    settingsFocusRequester: FocusRequester,
    // Whether focus may move into the menu now; it is refused otherwise, eg when a page has just
    // opened and focus would otherwise land in the first focusable place it finds
    canEnter: () -> Boolean,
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
                        if (!canEnter()) {
                            cancelFocusChange()
                        } else if (requestedFocusDirection == FocusDirection.Up) {
                            // Coming up from the page lands on the current page's item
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
                }.padding(start = margin, end = margin, top = Spacing.xl, bottom = Spacing.md),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            TopMenuIconButton(
                icon = Icons.Default.Search,
                text = stringResource(R.string.search),
                onClick = onSearch,
                modifier = Modifier.focusRequester(searchFocusRequester),
            )
            // Takes focus on entering the menu when Start is open, or no item's page is
            TopMenuIconButton(
                icon = Icons.Default.Home,
                text = stringResource(R.string.menu_start),
                onClick = onHome,
                selected = homeSelected,
                modifier =
                    Modifier.ifElse(
                        homeSelected || pages.none { it.selected },
                        Modifier.focusRequester(selectedFocusRequester),
                    ),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.Center),
        ) {
            pages.forEach { page ->
                NavButton(
                    text = page.label,
                    selected = page.selected,
                    onClick = page.onClick,
                    large = true,
                    modifier = Modifier.ifElse(page.selected, Modifier.focusRequester(selectedFocusRequester)),
                )
            }
        }
        TopMenuIconButton(
            icon = Icons.Default.Settings,
            text = stringResource(R.string.settings),
            onClick = onSettings,
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .focusRequester(settingsFocusRequester),
        )
    }
}

/**
 * A round button with an icon (search, Start, settings; Start also on the library pages). On focus it widens to show its label next
 * to the icon. A selected one (Start, while it's open) is filled like a selected page button
 */
@Composable
fun TopMenuIconButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = if (selected) NavButtonSelectedAlpha else NavButtonAlpha),
                contentColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                focusedContentColor = MaterialTheme.colorScheme.surface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(TopMenuIconPadding),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                modifier = Modifier.size(TopMenuIconSize),
            )
            AnimatedVisibility(
                visible = focused,
                enter = expandHorizontally() + fadeIn(),
                exit = shrinkHorizontally() + fadeOut(),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.padding(start = Spacing.sm, end = Spacing.xs),
                )
            }
        }
    }
}

private val TopMenuIconSize = 20.dp
private val TopMenuIconPadding = 10.dp
