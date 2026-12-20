package com.github.damontecres.wholphin.ui.discover

import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.SeerrAvailability
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.preferences.AppPreferences
import com.github.damontecres.wholphin.preferences.DiscoverFutureTitles
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.successValue
import java.time.LocalDate

/**
 * Which Discover (Seerr) titles to show, from the Discover settings.
 *
 * A "future" title is a movie or series with no release date or one after today. People are never
 * future titles.
 */
data class DiscoverVisibility(
    val hideInLibrary: Boolean = true,
    val futureTitles: DiscoverFutureTitles = DiscoverFutureTitles.FUTURE_SHOW_SEPARATE,
) {
    /** Whether the upcoming carousels are shown at all */
    val showUpcoming: Boolean get() = futureTitles != DiscoverFutureTitles.FUTURE_HIDE_ALL

    /** Seerr marks the title as available (or partly available, e.g. some seasons) in the library */
    fun isInLibrary(item: DiscoverItem): Boolean =
        item.availability == SeerrAvailability.AVAILABLE ||
            item.availability == SeerrAvailability.PARTIALLY_AVAILABLE

    fun isFuture(
        item: DiscoverItem,
        today: LocalDate = LocalDate.now(),
    ): Boolean = item.isTitle() && (item.releaseDate == null || item.releaseDate.isAfter(today))

    /** Whether to show [item] at all (ignores which carousel it belongs in) */
    fun shows(
        item: DiscoverItem,
        today: LocalDate = LocalDate.now(),
    ): Boolean {
        if (hideInLibrary && isInLibrary(item)) return false
        return when (futureTitles) {
            DiscoverFutureTitles.FUTURE_HIDE_ALL -> !isFuture(item, today)
            DiscoverFutureTitles.FUTURE_HIDE_NO_DATE -> !(item.isTitle() && item.releaseDate == null)
            else -> true
        }
    }

    private fun DiscoverItem.isTitle() = type == SeerrItemType.MOVIE || type == SeerrItemType.TV

    companion object {
        fun from(prefs: AppPreferences): DiscoverVisibility =
            prefs.interfacePreferences.discoverPreferences.let {
                DiscoverVisibility(
                    hideInLibrary = !it.showInLibrary,
                    futureTitles =
                        it.futureTitles.takeIf { f -> f != DiscoverFutureTitles.UNRECOGNIZED }
                            ?: DiscoverFutureTitles.FUTURE_SHOW_SEPARATE,
                )
            }
    }
}

/**
 * Applies [visibility] to the Discover page rows. Future titles in the trending, movie and series
 * rows move to the matching upcoming row (their own carousel) instead of being mixed in.
 */
fun DiscoverState.applyVisibility(
    visibility: DiscoverVisibility,
    today: LocalDate = LocalDate.now(),
): DiscoverState {
    val moved =
        listOfNotNull(trending.items.successValue, movies.items.successValue, tv.items.successValue)
            .flatten()
            .filter { visibility.isFuture(it, today) }

    fun DiscoverRowData.released() =
        mapItems { list -> list.filter { visibility.shows(it, today) && !visibility.isFuture(it, today) } }

    fun DiscoverRowData.upcoming(type: SeerrItemType) =
        mapItems { list ->
            (list + moved.filter { it.type == type })
                .distinctBy { it.id }
                .filter { visibility.shows(it, today) }
        }

    return copy(
        trending = trending.released(),
        movies = movies.released(),
        tv = tv.released(),
        upcomingMovies = upcomingMovies.upcoming(SeerrItemType.MOVIE),
        upcomingTv = upcomingTv.upcoming(SeerrItemType.TV),
    )
}

private fun DiscoverRowData.mapItems(transform: (List<DiscoverItem>) -> List<DiscoverItem>): DiscoverRowData =
    when (val state = items) {
        is DataLoadingState.Success -> {
            copy(items = DataLoadingState.Success(transform(state.data)))
        }

        else -> {
            this
        }
    }
