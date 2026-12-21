package com.github.damontecres.wholphin.ui.detail.discover

import android.content.Context
import com.github.damontecres.wholphin.api.seerr.BlocklistApi.MediaTypeBlocklistTmdbIdDelete
import com.github.damontecres.wholphin.api.seerr.infrastructure.ClientException
import com.github.damontecres.wholphin.api.seerr.model.Blocklist
import com.github.damontecres.wholphin.api.seerr.model.MediaInfo
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.DiscoverRating
import com.github.damontecres.wholphin.data.model.SeerrAvailability
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.SeerrServerRepository
import com.github.damontecres.wholphin.services.SeerrService
import com.github.damontecres.wholphin.services.TmdbService
import com.github.damontecres.wholphin.services.crewJobRank
import com.github.damontecres.wholphin.services.jellyfinId
import com.github.damontecres.wholphin.services.jellyfinIdAsString
import com.github.damontecres.wholphin.services.orderCrew
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.showToast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import timber.log.Timber

suspend fun getDiscoverRating(
    id: Int,
    func: suspend () -> DiscoverRating,
): DiscoverRating? =
    try {
        func.invoke()
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: ClientException) {
        if (ex.statusCode == 404) {
            Timber.w("No rating for %s", id)
        } else {
            Timber.e(ex, "Error fetching rating for %s", id)
        }
        null
    } catch (ex: Exception) {
        Timber.e(ex, "Error fetching rating for %s", id)
        null
    }

/**
 * Navigates to the Jellyfin media item if the [mediaInfo] has a valid [jellyfinId]
 *
 * If not, a error toast is shown
 */
suspend fun goToButtonDiscover(
    mediaInfo: MediaInfo?,
    type: BaseItemKind,
    context: Context,
    navigationManager: NavigationManager,
) {
    val id = mediaInfo?.jellyfinId
    if (id != null) {
        navigationManager.navigateTo(
            Destination.MediaItem(
                itemId = id,
                type = type,
            ),
        )
    } else {
        val stringId = mediaInfo?.jellyfinIdAsString
        val msg =
            if (stringId.isNotNullOrBlank()) {
                "Unknown Jellyfin ID: $stringId"
            } else {
                "No Jellyfin ID found"
            }
        Timber.w(
            "Unknown jellyfinId for tmdb=%s: %s/%s",
            mediaInfo?.tmdbId,
            mediaInfo?.jellyfinMediaId,
            mediaInfo?.jellyfinMediaId4k,
        )
        showToast(context, msg)
    }
}

/**
 * Marker interface for a [androidx.lifecycle.ViewModel] used for Discover features
 */
interface DiscoverViewModel {
    val seerrService: SeerrService
    val seerrServerRepository: SeerrServerRepository
}

/**
 * Toggle the blocklist status of an item
 */
suspend fun DiscoverViewModel.toggleBlocklist(
    context: Context,
    itemId: Int,
    availability: SeerrAvailability,
) {
    if (availability == SeerrAvailability.BLOCKLISTED) {
        seerrService.api.blocklistApi.blocklistTmdbIdDelete(
            tmdbId = itemId.toString(),
            mediaType = MediaTypeBlocklistTmdbIdDelete.TV,
        )
    } else {
        val userId = seerrServerRepository.currentUserId.firstOrNull()
        if (userId != null) {
            seerrService.api.blocklistApi.blocklistPost(
                Blocklist(
                    tmdbId = itemId,
                    mediaType = Blocklist.MediaType.TV,
//                    title = item.title,
                    user = userId,
                ),
            )
        } else {
            Timber.w("Seerr userId is null")
            showToast(context, "An error occurred")
        }
    }
}

/**
 * The "Behind the camera" row: one card per person with their jobs joined, such as "Director &
 * Writer", directors first, then writers, the director of photography, producers, editors,
 * composers, production and costume design and special or visual effects, a few of each.
 * A person is placed by their first job in that order
 */
fun List<DiscoverItem>.mergeJobs(): List<DiscoverItem> =
    orderCrew(
        personId = { it.id },
        rank = { crewJobRank(it.subtitle) },
        job = { it.subtitle },
        withJobs = { item, jobs -> item.copy(subtitle = jobs) },
    )

/**
 * Up to [MAX_DISCOVER_BACKDROPS] backdrop addresses for a Discover page: TMDB's backdrops without
 * text, best rated first. Only with a TMDB key at build time; without one there are none
 */
suspend fun discoverBackdropUrls(
    seerrService: SeerrService,
    tmdbService: TmdbService,
    isSeries: Boolean,
    tmdbId: Int,
): List<String> =
    try {
        val paths =
            tmdbService
                .backdropPaths(isSeries, tmdbId)
                .orEmpty()
                .distinct()
                .take(MAX_DISCOVER_BACKDROPS)
        paths.mapNotNull { seerrService.createImageUrl(ImageType.BACKDROP, it, null) }
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        Timber.w(ex, "Error fetching backdrops for %s", tmdbId)
        emptyList()
    }
