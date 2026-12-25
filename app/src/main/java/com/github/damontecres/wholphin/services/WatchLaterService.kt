package com.github.damontecres.wholphin.services

import android.content.Context
import android.widget.Toast
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.showToast
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.LocationType
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetPlaylistItemsRequest
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves items to the user's watchlist ("Vill se" in Swedish): a private server playlist, or the server's Likes flag.
 *
 * Playlist: found by name (case-insensitive) and created on first use. A series (or an episode or season
 * of one) is saved as season 1 episode 1 only, not the whole series.
 *
 * Likes: the item is liked on the server, so the list is shared with the web client and other apps.
 * A series (or an episode or season of one) is liked as the series itself.
 */
@Singleton
class WatchLaterService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val api: ApiClient,
        private val serverRepository: ServerRepository,
        private val playlistCreator: PlaylistCreator,
        private val watchlistPlaylistStore: WatchlistPlaylistStore,
    ) {
        private val mutex = Mutex()

        suspend fun add(item: BaseItem) =
            mutex.withLock {
                try {
                    val name =
                        when (val setting = watchlistPlaylistStore.setting()) {
                            WatchlistSetting.Off -> return@withLock

                            // watchlist is off for this account
                            WatchlistSetting.Likes -> return@withLock addLike(item)

                            is WatchlistSetting.Playlist -> setting.name
                        }
                    val target = targetFor(item)
                    if (target == null) {
                        showToast(context, "Can't save this item", Toast.LENGTH_SHORT)
                        return@withLock
                    }
                    val (itemId, title) = target
                    val playlistId = findPlaylist(name)
                    if (playlistId == null) {
                        playlistCreator.createServerPlaylist(name, listOf(itemId))
                        showToast(context, "✓ $title saved to $name", Toast.LENGTH_SHORT)
                    } else if (contains(playlistId, itemId)) {
                        showToast(context, "$title is already in $name", Toast.LENGTH_SHORT)
                    } else {
                        playlistCreator.addToServerPlaylist(playlistId, itemId)
                        showToast(context, "✓ $title saved to $name", Toast.LENGTH_SHORT)
                    }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error saving %s to watch later", item.id)
                    showToast(context, "Error: ${ex.localizedMessage}", Toast.LENGTH_SHORT)
                }
            }

        /** Likes [item] (a series for its episodes and seasons) on the server */
        private suspend fun addLike(item: BaseItem) {
            val (itemId, title, alreadyLiked) =
                when (item.type) {
                    BaseItemKind.SERIES, BaseItemKind.SEASON, BaseItemKind.EPISODE -> {
                        val seriesId =
                            (if (item.type == BaseItemKind.SERIES) item.id else item.data.seriesId)
                                ?: return cantSave()
                        val series = api.userLibraryApi.getItem(seriesId, serverRepository.currentUser?.id).content
                        Triple(seriesId, series.name ?: "", series.userData?.likes == true)
                    }

                    BaseItemKind.MOVIE -> {
                        Triple(item.id, item.title ?: "", item.data.userData?.likes == true)
                    }

                    else -> {
                        return cantSave()
                    }
                }
            if (alreadyLiked) {
                showToast(context, "$title is already in your list", Toast.LENGTH_SHORT)
            } else {
                api.userLibraryApi.updateUserItemRating(itemId, serverRepository.currentUser?.id, likes = true)
                showToast(context, "✓ $title saved to your list", Toast.LENGTH_SHORT)
            }
        }

        private fun cantSave() = showToast(context, "Can't save this item", Toast.LENGTH_SHORT)

        /** Series, seasons and episodes are saved as the first episode (s1e1) of the series */
        private suspend fun targetFor(item: BaseItem): Pair<UUID, String>? =
            when (item.type) {
                BaseItemKind.SERIES, BaseItemKind.SEASON, BaseItemKind.EPISODE -> {
                    val seriesId = if (item.type == BaseItemKind.SERIES) item.id else item.data.seriesId
                    seriesId?.let { firstEpisode(it) }
                }

                BaseItemKind.MOVIE, BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO -> {
                    item.id to (item.title ?: "")
                }

                else -> {
                    null
                }
            }

        /** Season 1 episode 1, falling back to the first regular episode if numbering is missing */
        private suspend fun firstEpisode(seriesId: UUID): Pair<UUID, String>? {
            val episodes =
                api.libraryApi
                    .getItems(
                        GetItemsRequest(
                            parentId = seriesId,
                            includeItemTypes = listOf(BaseItemKind.EPISODE),
                            recursive = true,
                            excludeLocationTypes = listOf(LocationType.VIRTUAL),
                            sortBy = listOf(ItemSortBy.PARENT_INDEX_NUMBER, ItemSortBy.INDEX_NUMBER),
                            sortOrder = listOf(SortOrder.ASCENDING, SortOrder.ASCENDING),
                            limit = 30,
                        ),
                    ).content.items
            val episode =
                episodes.firstOrNull { it.parentIndexNumber == 1 && it.indexNumber == 1 }
                    ?: episodes.firstOrNull { (it.parentIndexNumber ?: 0) > 0 }
                    ?: episodes.firstOrNull()
            return episode?.let { it.id to (it.seriesName ?: it.name ?: "") }
        }

        private suspend fun findPlaylist(name: String): UUID? =
            playlistCreator
                .getServerPlaylists(name, null)
                .firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?.id

        private suspend fun contains(
            playlistId: UUID,
            itemId: UUID,
        ): Boolean {
            val userId = serverRepository.currentUser?.id
            val items =
                api.playlistApi
                    .getPlaylistItems(GetPlaylistItemsRequest(playlistId = playlistId, userId = userId))
                    .content.items
            return items.any { it.id == itemId }
        }
    }
