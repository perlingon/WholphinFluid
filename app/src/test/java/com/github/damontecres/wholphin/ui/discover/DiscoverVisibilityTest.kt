package com.github.damontecres.wholphin.ui.discover

import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.SeerrAvailability
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.preferences.DiscoverFutureTitles
import com.github.damontecres.wholphin.ui.util.EmptyStringProvider
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.DiscoverRequestType
import com.github.damontecres.wholphin.util.successValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DiscoverVisibilityTest {
    private val today = LocalDate.of(2026, 6, 1)

    private fun item(
        id: Int,
        type: SeerrItemType = SeerrItemType.MOVIE,
        releaseDate: LocalDate? = today.minusYears(1),
        availability: SeerrAvailability = SeerrAvailability.UNKNOWN,
    ) = DiscoverItem(
        id = id,
        type = type,
        title = "Title $id",
        subtitle = null,
        overview = null,
        availability = availability,
        releaseDate = releaseDate,
        posterUrl = null,
        backDropUrl = null,
        logoUrl = null,
        jellyfinItemId = null,
    )

    private fun row(vararg items: DiscoverItem) =
        DiscoverRowData(
            EmptyStringProvider,
            DataLoadingState.Success(items.toList()),
            DiscoverRequestType.UNKNOWN,
        )

    private fun DiscoverRowData.ids() = items.successValue.orEmpty().map { it.id }

    @Test
    fun hidesTitlesInLibraryByDefault() {
        val visibility = DiscoverVisibility()
        assertFalse(visibility.shows(item(1, availability = SeerrAvailability.AVAILABLE), today))
        assertFalse(visibility.shows(item(2, availability = SeerrAvailability.PARTIALLY_AVAILABLE), today))
        assertTrue(visibility.shows(item(3, availability = SeerrAvailability.PENDING), today))
        assertTrue(
            DiscoverVisibility(hideInLibrary = false)
                .shows(item(1, availability = SeerrAvailability.AVAILABLE), today),
        )
    }

    @Test
    fun futureTitleModes() {
        val dated = item(1, releaseDate = today.plusMonths(2))
        val undated = item(2, releaseDate = null)
        val released = item(3)
        val person = item(4, type = SeerrItemType.PERSON, releaseDate = null)

        val noDate = DiscoverVisibility(futureTitles = DiscoverFutureTitles.FUTURE_HIDE_NO_DATE)
        assertTrue(noDate.shows(dated, today))
        assertFalse(noDate.shows(undated, today))
        assertTrue(noDate.shows(person, today))

        val all = DiscoverVisibility(futureTitles = DiscoverFutureTitles.FUTURE_HIDE_ALL)
        assertFalse(all.shows(dated, today))
        assertFalse(all.shows(undated, today))
        assertTrue(all.shows(released, today))
        assertTrue(all.shows(person, today))
        assertFalse(all.showUpcoming)
    }

    @Test
    fun futureTitlesMoveToUpcomingRows() {
        val state =
            DiscoverState(
                trending = row(item(1), item(2, releaseDate = today.plusDays(10)), item(3, SeerrItemType.TV, null)),
                movies = row(item(4), item(5, releaseDate = today.plusYears(1))),
                tv = row(item(6, SeerrItemType.TV)),
                upcomingMovies = row(item(7, releaseDate = today.plusDays(3))),
                upcomingTv = row(item(8, SeerrItemType.TV, today.plusDays(5))),
            ).applyVisibility(DiscoverVisibility(), today)

        assertEquals(listOf(1), state.trending.ids())
        assertEquals(listOf(4), state.movies.ids())
        assertEquals(listOf(6), state.tv.ids())
        assertEquals(listOf(7, 2, 5), state.upcomingMovies.ids())
        assertEquals(listOf(8, 3), state.upcomingTv.ids())
    }
}
