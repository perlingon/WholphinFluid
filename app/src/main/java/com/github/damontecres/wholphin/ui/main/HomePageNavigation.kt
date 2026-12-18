package com.github.damontecres.wholphin.ui.main

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.components.NavButtonRow
import com.github.damontecres.wholphin.ui.components.TabDetails
import com.github.damontecres.wholphin.ui.main.settings.Library
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import org.jellyfin.sdk.model.api.CollectionType

/**
 * The home page's page navigation, under its first carousel: buttons to the movies, shows,
 * collections and playlists libraries and to favorites. A button whose library the user doesn't
 * have is left out
 */
@Composable
fun HomePageNavigation(
    libraries: List<Library>,
    navigateTo: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttons =
        remember(libraries) {
            fun library(type: CollectionType) =
                libraries
                    .firstOrNull { it.collectionType == type && !it.isRecordingFolder }
                    ?.let { Destination.MediaItem(it.itemId, it.type, it.collectionType) }
            listOfNotNull(
                library(CollectionType.MOVIES)?.let { R.string.movies_title to it },
                library(CollectionType.TVSHOWS)?.let { R.string.library_shows to it },
                library(CollectionType.BOXSETS)?.let { R.string.collections to it },
                R.string.favorites to Destination.Favorites,
                library(CollectionType.PLAYLISTS)?.let { R.string.playlists to it },
            )
        }
    val tabs = remember(buttons) { buttons.map { TabDetails(it.first) } }
    NavButtonRow(
        // None is selected: each button opens a page
        selectedTabIndex = -1,
        tabs = tabs,
        onClick = { index -> buttons.getOrNull(index)?.let { navigateTo(it.second) } },
        modifier =
            modifier.padding(
                start = FluidLayout.rowStart(Spacing.card),
                top = Spacing.sm,
                bottom = Spacing.item,
            ),
    )
}
