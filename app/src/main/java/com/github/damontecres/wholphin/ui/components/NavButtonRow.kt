package com.github.damontecres.wholphin.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.nav.TopMenuIconButton
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus

/**
 * A page's tabs as a row of buttons, for the library pages (Movies, Shows). A button switches the
 * page when it's clicked, not when it's focused. The row sits at the top of the page, so up from it
 * goes to the top menu
 */
@Composable
fun NavButtonRow(
    selectedTabIndex: Int,
    tabs: List<TabDetails>,
    onClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    label: String? = null,
    // A round Start (home) button first, before the label
    onHome: (() -> Unit)? = null,
    // More buttons before the tabs. Focus coming into the row still lands on a tab
    leading: (@Composable () -> Unit)? = null,
    // More buttons after the tabs
    trailing: (@Composable () -> Unit)? = null,
) {
    val currentSelectedTabIndex by rememberUpdatedState(selectedTabIndex)
    // The Start button only takes focus once the row has it (left from the first button), so
    // focus coming into the row, eg when the page opens, lands on a button
    var rowHasFocus by remember { mutableStateOf(false) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .onFocusChanged { rowHasFocus = it.hasFocus }
                .focusGroup()
                .focusProperties {
                    onEnter = {
                        // From left or right, the first or last button; otherwise the selected one,
                        // or the first when none is selected (home page)
                        val tab =
                            when (requestedFocusDirection) {
                                FocusDirection.Left -> tabs.lastOrNull()
                                FocusDirection.Right -> tabs.firstOrNull()
                                else -> tabs.getOrNull(currentSelectedTabIndex) ?: tabs.firstOrNull()
                            }
                        tab?.tabFocusRequester?.tryRequestFocus()
                    }
                },
    ) {
        if (onHome != null) {
            TopMenuIconButton(
                icon = Icons.Default.Home,
                text = stringResource(R.string.menu_start),
                onClick = onHome,
                modifier = Modifier.focusProperties { canFocus = rowHasFocus },
            )
        }
        // The page's name before the buttons: the buttons' size, weight and padding (none on the
        // left), not focusable
        if (label != null) {
            val padding = navButtonPadding(large)
            Text(
                text = label,
                style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                modifier =
                    Modifier.padding(
                        // With the row's own gap: 32 dp from the Start button, a little less to the
                        // first button than between a button's text and its edge
                        start = if (onHome != null) Spacing.xl - Spacing.sm else 0.dp,
                        end = padding.calculateEndPadding(LayoutDirection.Ltr) - Spacing.sm,
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding(),
                    ),
            )
        }
        leading?.invoke()
        tabs.forEachIndexed { index, tab ->
            NavButton(
                text = tab.title.getString(),
                selected = index == selectedTabIndex,
                onClick = { onClick(index) },
                large = large,
                modifier = Modifier.focusRequester(tab.tabFocusRequester),
            )
        }
        trailing?.invoke()
    }
}

/**
 * A pill shaped button. The selected one is filled, the focused one takes the text colour as its
 * fill. Also the top menu's items
 */
@Composable
fun NavButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    // An icon before the text
    icon: ImageVector? = null,
    // No background until focused
    transparent: Boolean = false,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor =
                    when {
                        transparent -> Color.Transparent
                        selected -> Color.White.copy(alpha = NavButtonSelectedAlpha)
                        else -> Color.White.copy(alpha = NavButtonAlpha)
                    },
                contentColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                focusedContentColor = MaterialTheme.colorScheme.surface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.padding(navButtonPadding(large)),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(if (large) 20.dp else 16.dp),
                )
            }
            Text(
                text = text,
                style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

private fun navButtonPadding(large: Boolean) =
    if (large) {
        PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm + Spacing.xs)
    } else {
        PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm)
    }

const val NavButtonAlpha = .08f
const val NavButtonSelectedAlpha = .24f
