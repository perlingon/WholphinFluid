package com.github.damontecres.wholphin.ui.main

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.components.NavButton
import com.github.damontecres.wholphin.ui.components.NavButtonRow
import com.github.damontecres.wholphin.ui.components.TabDetails
import com.github.damontecres.wholphin.ui.main.settings.Library
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.nav.LocalOpenSearch
import com.github.damontecres.wholphin.ui.nav.NavDrawerItem
import com.github.damontecres.wholphin.ui.nav.ServerNavDrawerItem
import com.github.damontecres.wholphin.ui.nav.itemDestination
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.util.StringStringProvider
import org.jellyfin.sdk.model.api.CollectionType

/**
 * The home page's page navigation, under its first carousel: the navigation menu's items as the
 * user arranged them in the settings (the same items, in the same order, as the top menu)
 */
@Composable
fun HomePageNavigation(
    items: List<NavDrawerItem>,
    allLibraries: List<Library>,
    navigateTo: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val buttons =
        remember(items, allLibraries) {
            items.mapNotNull { item -> item.itemDestination?.let { item.menuLabel(context, allLibraries) to it } }
        }
    val tabs = remember(buttons) { buttons.map { TabDetails(StringStringProvider(it.first)) } }
    NavButtonRow(
        // None is selected: each button opens a page
        selectedTabIndex = -1,
        tabs = tabs,
        onClick = { index -> buttons.getOrNull(index)?.let { navigateTo(it.second) } },
        large = true,
        // Search last, opening the search panel
        trailing = {
            val openSearch = LocalOpenSearch.current
            NavButton(
                text = stringResource(R.string.search),
                selected = false,
                onClick = openSearch,
                large = true,
                icon = Icons.Default.Search,
            )
        },
        modifier =
            modifier.padding(
                start = FluidLayout.rowStart(Spacing.card),
                top = Spacing.md,
                bottom = Spacing.xxl,
            ),
    )
}

/**
 * The name of a navigation menu item, on the home page and in the top menu. A movies, shows,
 * collections or playlists library that is the only one of its kind gets the app's own word for it;
 * other libraries keep their names
 */
fun NavDrawerItem.menuLabel(
    context: Context,
    allLibraries: List<Library>,
): String {
    if (this is ServerNavDrawerItem) {
        val word = LibraryOwnWords[type]?.takeIf { allLibraries.count { it.collectionType == type } == 1 }
        if (word != null) return context.getString(word)
    }
    return name(context)
}

/** The app's own words for libraries that are the only one of their kind */
val LibraryOwnWords =
    mapOf(
        CollectionType.MOVIES to R.string.movies_title,
        CollectionType.TVSHOWS to R.string.library_shows,
        CollectionType.BOXSETS to R.string.collections,
        CollectionType.PLAYLISTS to R.string.playlists,
    )
