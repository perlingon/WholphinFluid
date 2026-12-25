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
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.model.api.BaseItemKind
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves items to the user's watchlist ("Vill se" in Swedish), which is the server's per-user Likes flag,
 * so the list is shared with the web client and other apps.
 * A series (or an episode or season of one) is liked as the series itself, not as an episode.
 */
@Singleton
class WatchLaterService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val api: ApiClient,
        private val serverRepository: ServerRepository,
        private val watchlistStore: WatchlistStore,
    ) {
        private val mutex = Mutex()

        suspend fun add(item: BaseItem) =
            mutex.withLock {
                try {
                    if (!watchlistStore.enabled()) return@withLock // watchlist is off for this account
                    val userId = serverRepository.currentUser?.id
                    val (itemId, title, alreadyLiked) =
                        when (item.type) {
                            BaseItemKind.SERIES, BaseItemKind.SEASON, BaseItemKind.EPISODE -> {
                                val seriesId =
                                    (if (item.type == BaseItemKind.SERIES) item.id else item.data.seriesId)
                                        ?: return@withLock cantSave()
                                val series = api.libraryApi.getItem(seriesId, userId).content
                                Triple(seriesId, series.name ?: "", series.userData?.likes == true)
                            }

                            BaseItemKind.MOVIE, BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO -> {
                                Triple(item.id, item.title ?: "", item.data.userData?.likes == true)
                            }

                            else -> {
                                return@withLock cantSave()
                            }
                        }
                    if (alreadyLiked) {
                        showToast(context, "$title is already in your list", Toast.LENGTH_SHORT)
                    } else {
                        api.userDataApi.updateUserItemRating(itemId, userId, likes = true)
                        showToast(context, "✓ $title saved to your list", Toast.LENGTH_SHORT)
                    }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error saving %s to watch later", item.id)
                    showToast(context, "Error: ${ex.localizedMessage}", Toast.LENGTH_SHORT)
                }
            }

        private suspend fun cantSave() = showToast(context, "Can't save this item", Toast.LENGTH_SHORT)
    }
