package com.github.damontecres.wholphin.services

import android.content.Context
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.showToast
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.model.api.UserItemDataDto
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thrown when the server answered a watched/favorite change, but the user data it sent back
 * doesn't show the change, so it most likely wasn't saved
 */
class UserDataNotSavedException(
    message: String,
) : Exception(message)

/**
 * Handles toggling media as favorited or watched
 *
 * Every call names the signed in user explicitly, retries once on a network error and checks
 * the user data the server sends back. If the change isn't in it, the call throws so the
 * caller can undo what it already showed on screen.
 */
@Singleton
class FavoriteWatchManager
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val api: ApiClient,
        private val datePlayedService: DatePlayedService,
        private val serverRepository: ServerRepository,
    ) {
        private val userId: UUID? get() = serverRepository.currentUser?.id

        suspend fun setWatched(
            itemId: UUID,
            played: Boolean,
        ): UserItemDataDto {
            datePlayedService.invalidate(itemId)
            val result =
                withRetry("setWatched($itemId, $played)") {
                    if (played) {
                        api.userDataApi.markPlayedItem(itemId, userId = userId).content
                    } else {
                        api.userDataApi.markUnplayedItem(itemId, userId = userId).content
                    }
                }
            Timber.i(
                "setWatched %s played=%s -> server played=%s position=%s",
                itemId,
                played,
                result.played,
                result.playbackPositionTicks,
            )
            if (result.played != played) {
                throw UserDataNotSavedException(
                    "Server did not save the watched status (played=${result.played})",
                )
            }
            // The last played date changed too, so clear it again in case something read it meanwhile
            datePlayedService.invalidate(itemId)
            return result
        }

        suspend fun setFavorite(
            itemId: UUID,
            favorite: Boolean,
        ): UserItemDataDto {
            val result =
                withRetry("setFavorite($itemId, $favorite)") {
                    if (favorite) {
                        api.userDataApi.markFavoriteItem(itemId, userId = userId).content
                    } else {
                        api.userDataApi.unmarkFavoriteItem(itemId, userId = userId).content
                    }
                }
            Timber.i("setFavorite %s favorite=%s -> server %s", itemId, favorite, result.isFavorite)
            if (result.isFavorite != favorite) {
                throw UserDataNotSavedException(
                    "Server did not save the favorite (isFavorite=${result.isFavorite})",
                )
            }
            return result
        }

        /**
         * [setWatched] that shows a toast instead of throwing when the server doesn't save it.
         * Returns whether it was saved.
         */
        suspend fun trySetWatched(
            itemId: UUID,
            played: Boolean,
        ): Boolean =
            tryOrToast("watched status", itemId) {
                setWatched(itemId, played)
            }

        /**
         * [setFavorite] that shows a toast instead of throwing when the server doesn't save it.
         * Returns whether it was saved.
         */
        suspend fun trySetFavorite(
            itemId: UUID,
            favorite: Boolean,
        ): Boolean =
            tryOrToast("favorite", itemId) {
                setFavorite(itemId, favorite)
            }

        private suspend fun tryOrToast(
            name: String,
            itemId: UUID,
            block: suspend () -> Unit,
        ): Boolean =
            try {
                block.invoke()
                true
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.e(ex, "Could not save %s for %s", name, itemId)
                showToast(context, "Couldn't save the $name on the server: ${ex.localizedMessage}")
                false
            }

        suspend fun removeContinueWatching(item: BaseItem) {
            setWatched(item.id, false)
        }

        /**
         * Runs [block], and once more after a short pause if it failed for a reason other than
         * the server refusing it (e.g. a dropped connection)
         */
        private suspend fun <T> withRetry(
            name: String,
            block: suspend () -> T,
        ): T =
            try {
                block.invoke()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: InvalidStatusException) {
                Timber.e(ex, "%s refused by server: %s", name, ex.status)
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "%s failed, retrying once", name)
                delay(RETRY_DELAY_MS)
                block.invoke()
            }

        companion object {
            private const val RETRY_DELAY_MS = 1000L
        }
    }

/**
 * A copy of this item showing it as watched or unwatched, for showing a change before the server
 * has answered. Either way the resume position is cleared, as the server does.
 */
fun BaseItem.withPlayed(played: Boolean): BaseItem =
    data.userData?.let { userData ->
        copy(
            data =
                data.copy(
                    userData =
                        userData.copy(
                            played = played,
                            playbackPositionTicks = 0L,
                            playedPercentage = null,
                        ),
                ),
        )
    } ?: this

/**
 * A copy of this item showing it as a favorite or not, for showing a change before the server
 * has answered
 */
fun BaseItem.withFavorite(favorite: Boolean): BaseItem =
    data.userData?.let { userData ->
        copy(data = data.copy(userData = userData.copy(isFavorite = favorite)))
    } ?: this
