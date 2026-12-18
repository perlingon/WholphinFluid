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
import com.github.damontecres.wholphin.ui.util.ResStringProvider
import com.github.damontecres.wholphin.ui.util.StringStringProvider
import org.jellyfin.sdk.model.api.CollectionType

/**
 * The home page's page navigation, under its first carousel: the user's libraries as Jellyfin's
 * "My media" lists them (same libraries, same order), with Favorites before the playlists (or
 * last). A movies, shows, collections or playlists library that is the only one of its kind gets
 * the app's own word for it; other libraries keep their names
 */
@Composable
fun HomePageNavigation(
    libraries: List<Library>,
    navigateTo: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttons =
        remember(libraries) {
            val counts = libraries.groupingBy { it.collectionType }.eachCount()
            val items =
                libraries.map { library ->
                    val word =
                        LibraryOwnWords[library.collectionType]?.takeIf { counts[library.collectionType] == 1 }
                    val title = word?.let { ResStringProvider(it) } ?: StringStringProvider(library.name)
                    val destination =
                        if (library.isRecordingFolder) {
                            Destination.Recordings(library.itemId)
                        } else {
                            Destination.MediaItem(library.itemId, library.type, library.collectionType)
                        }
                    title to destination
                }
            val favorites = ResStringProvider(R.string.favorites) to Destination.Favorites
            val playlistsAt = libraries.indexOfFirst { it.collectionType == CollectionType.PLAYLISTS }
            if (playlistsAt >= 0) {
                items.take(playlistsAt) + favorites + items.drop(playlistsAt)
            } else {
                items + favorites
            }
        }
    val tabs = remember(buttons) { buttons.map { TabDetails(it.first) } }
    NavButtonRow(
        // None is selected: each button opens a page
        selectedTabIndex = -1,
        tabs = tabs,
        onClick = { index -> buttons.getOrNull(index)?.let { navigateTo(it.second) } },
        large = true,
        modifier =
            modifier.padding(
                start = FluidLayout.rowStart(Spacing.card),
                top = Spacing.xl,
                bottom = Spacing.item + Spacing.md,
            ),
    )
}

/** The app's own words for libraries that are the only one of their kind */
val LibraryOwnWords =
    mapOf(
        CollectionType.MOVIES to R.string.movies_title,
        CollectionType.TVSHOWS to R.string.library_shows,
        CollectionType.BOXSETS to R.string.collections,
        CollectionType.PLAYLISTS to R.string.playlists,
    )
