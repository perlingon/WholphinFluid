package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.Assert
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class CurrentRowTest {
    private val now = LocalDateTime.of(2026, 12, 18, 14, 0)

    private fun movie(
        daysAgo: Long? = null,
        year: Int = 2020,
        collection: String? = null,
        critic: Float? = null,
        audience: Float? = null,
        premiere: LocalDateTime? = null,
    ) = BaseItemDto(
        id = UUID.randomUUID(),
        type = BaseItemKind.MOVIE,
        dateCreated = daysAgo?.let { now.minusDays(it) },
        productionYear = year,
        providerIds = collection?.let { mapOf("TmdbCollection" to it) },
        criticRating = critic,
        communityRating = audience,
        premiereDate = premiere,
    )

    private fun episode(
        season: UUID,
        seasonNumber: Int,
        number: Int,
        series: UUID = UUID.randomUUID(),
    ) = BaseItemDto(
        id = UUID.randomUUID(),
        type = BaseItemKind.EPISODE,
        seasonId = season,
        seriesId = series,
        parentIndexNumber = seasonNumber,
        indexNumber = number,
        dateCreated = now.minusDays(2),
    )

    private fun candidate(
        kind: CurrentRow.Kind,
        dto: BaseItemDto = movie(),
        daysAgo: Long = 1,
    ) = CurrentRow.Candidate(BaseItem(dto), kind, now.minusDays(daysAgo))

    @Test
    fun `new movies are two weeks, this year's a month`() {
        Assert.assertTrue(CurrentRow.isNewMovie(movie(daysAgo = 10), now))
        Assert.assertFalse(CurrentRow.isNewMovie(movie(daysAgo = 20), now))
        Assert.assertTrue(CurrentRow.isNewMovie(movie(daysAgo = 20, year = 2026), now))
        Assert.assertFalse(CurrentRow.isNewMovie(movie(daysAgo = 40, year = 2026), now))
    }

    @Test
    fun `film series parts added within a week go together`() {
        val a = movie(daysAgo = 1, collection = "1")
        val b = movie(daysAgo = 3, collection = "1")
        val c = movie(daysAgo = 2, collection = "2")
        val far1 = movie(daysAgo = 1, collection = "3")
        val far2 = movie(daysAgo = 12, collection = "3")
        val (together, alone) = CurrentRow.splitFilmSeries(listOf(a, b, c, far1, far2))
        Assert.assertEquals(listOf(listOf(a, b)), together)
        Assert.assertEquals(setOf(c, far1, far2), alone.toSet())
    }

    @Test
    fun `a new season shows its first episode, not a later one`() {
        val newSeason = UUID.randomUUID()
        val oldSeason = UUID.randomUUID()
        val specials = UUID.randomUUID()
        val first = episode(newSeason, 2, 1)
        val starts =
            CurrentRow.seasonStarts(
                listOf(
                    episode(newSeason, 2, 3),
                    first,
                    episode(newSeason, 2, 2),
                    // Only a later episode is new: the season isn't
                    episode(oldSeason, 1, 6),
                    episode(specials, 0, 1),
                ),
            )
        Assert.assertEquals(listOf(first), starts)
    }

    @Test
    fun `at most one unfinished movie and two episodes, eight in all`() {
        val candidates =
            List(3) { candidate(CurrentRow.Kind.RESUME_MOVIE) } +
                List(3) { candidate(CurrentRow.Kind.RESUME_EPISODE, episode(UUID.randomUUID(), 1, 2)) } +
                List(5) { candidate(CurrentRow.Kind.NEW_MOVIE) } +
                List(3) { candidate(CurrentRow.Kind.DISCOVER) }
        val result = CurrentRow.choose(candidates, now)
        val resumeMovies = candidates.filter { it.kind == CurrentRow.Kind.RESUME_MOVIE }.map { it.item.id }
        // 1 unfinished movie, 2 episodes, 3 new movies, 1 discover pick
        Assert.assertEquals(7, result.items.size)
        Assert.assertEquals(1, result.items.count { it.id in resumeMovies })
        Assert.assertEquals(2, result.items.count { it.type == BaseItemKind.EPISODE })
        Assert.assertTrue(result.items.take(3).all { it.id in resumeMovies || it.type == BaseItemKind.EPISODE })
        Assert.assertEquals(CurrentRow.Heading.MIXED, result.heading)
    }

    @Test
    fun `one series once`() {
        val series = UUID.randomUUID()
        val result =
            CurrentRow.choose(
                listOf(
                    candidate(CurrentRow.Kind.RESUME_EPISODE, episode(UUID.randomUUID(), 1, 3, series)),
                    candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 1, 4, series)),
                ),
                now,
            )
        Assert.assertEquals(1, result.items.size)
        Assert.assertEquals(CurrentRow.Heading.CONTINUE, result.heading)
    }

    @Test
    fun `the heading follows what the row holds`() {
        Assert.assertEquals(
            CurrentRow.Heading.NEW_EPISODES,
            CurrentRow.headingFor(listOf(CurrentRow.Kind.NEW_EPISODE, CurrentRow.Kind.NEW_SEASON)),
        )
        Assert.assertEquals(CurrentRow.Heading.NEW_MOVIES, CurrentRow.headingFor(listOf(CurrentRow.Kind.NEW_MOVIE)))
        Assert.assertEquals(
            CurrentRow.Heading.MIXED,
            CurrentRow.headingFor(listOf(CurrentRow.Kind.NEW_MOVIE, CurrentRow.Kind.WATCHLIST)),
        )
    }

    @Test
    fun `the daily picks stay the same through the day`() {
        val candidates = List(10) { candidate(CurrentRow.Kind.DISCOVER) }
        val morning = CurrentRow.choose(candidates, now.withHour(8)).items
        val evening = CurrentRow.choose(candidates, now.withHour(22)).items
        Assert.assertEquals(morning, evening)
    }

    @Test
    fun `worth discovering`() {
        val today = LocalDate.of(2026, 12, 18)
        Assert.assertTrue(CurrentRow.isWorthDiscovering(movie(critic = 85f), today))
        Assert.assertFalse(CurrentRow.isWorthDiscovering(movie(audience = 6.8f), today))
        // Released around this time of year
        Assert.assertTrue(
            CurrentRow.isWorthDiscovering(movie(audience = 6.8f, premiere = LocalDateTime.of(2001, 12, 10, 0, 0)), today),
        )
    }

    @Test
    fun `today's pick says why it was picked`() {
        val today = LocalDate.of(2026, 12, 18)
        val gem = movie(critic = 90f).copy(tags = listOf("Underseen"))
        val birthday = movie(critic = 90f, premiere = LocalDateTime.of(1996, 12, 20, 0, 0))
        Assert.assertEquals(CurrentRow.DiscoverReason.HIDDEN_GEM, CurrentRow.discoverReason(gem, today))
        Assert.assertEquals(CurrentRow.DiscoverReason.ANNIVERSARY, CurrentRow.discoverReason(birthday, today))
        Assert.assertEquals(30, CurrentRow.anniversaryYears(birthday, today))
        Assert.assertEquals(CurrentRow.DiscoverReason.CRITICS, CurrentRow.discoverReason(movie(critic = 85f), today))
        Assert.assertEquals(CurrentRow.DiscoverReason.AUDIENCE, CurrentRow.discoverReason(movie(audience = 7.8f), today))
    }

    @Test
    fun `a 70 percent majority drops the rest`() {
        val result =
            CurrentRow.choose(
                List(3) { candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 1, 2)) } +
                    candidate(CurrentRow.Kind.NEW_MOVIE),
                now,
            )
        // 3 of 4 are new episodes: 75 %
        Assert.assertEquals(3, result.items.size)
        Assert.assertEquals(CurrentRow.Heading.NEW_EPISODES, result.heading)
        Assert.assertNull(CurrentRow.majorityHeading(listOf(CurrentRow.Kind.NEW_MOVIE, CurrentRow.Kind.NEW_EPISODE)))
    }

    @Test
    fun `a series watched yesterday comes before a series added three days ago`() {
        val nextUp = candidate(CurrentRow.Kind.NEXT_UP, episode(UUID.randomUUID(), 2, 4), daysAgo = 1)
        val newSeason = candidate(CurrentRow.Kind.NEW_SEASON, episode(UUID.randomUUID(), 1, 1), daysAgo = 3)
        Assert.assertTrue(CurrentRow.score(nextUp, now) > CurrentRow.score(newSeason, now))
    }

    @Test
    fun `an unfinished title left alone long sinks faster`() {
        val week = candidate(CurrentRow.Kind.RESUME_MOVIE, daysAgo = 7)
        val month = candidate(CurrentRow.Kind.RESUME_MOVIE, daysAgo = 30)
        val months = candidate(CurrentRow.Kind.RESUME_MOVIE, daysAgo = 60)
        Assert.assertEquals(23.0, CurrentRow.score(week, now) - CurrentRow.score(month, now), 0.01)
        Assert.assertEquals(300.0, CurrentRow.score(month, now) - CurrentRow.score(months, now), 0.01)
    }

    @Test
    fun `a new episode of a series watched lately comes first`() {
        fun newEpisode(watchedDaysAgo: Long?) =
            CurrentRow.Candidate(
                BaseItem(episode(UUID.randomUUID(), 3, 2)),
                CurrentRow.Kind.NEW_EPISODE,
                now.minusDays(2),
                seriesWatched = watchedDaysAgo?.let { now.minusDays(it) },
            )
        Assert.assertTrue(CurrentRow.score(newEpisode(7), now) > CurrentRow.score(newEpisode(180), now))
        Assert.assertTrue(CurrentRow.score(newEpisode(30), now) > CurrentRow.score(newEpisode(null), now))
    }

    @Test
    fun `half the row is series and half movies while both have enough`() {
        val candidates =
            List(3) { candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 1, 2)) } +
                List(2) { candidate(CurrentRow.Kind.NEXT_UP, episode(UUID.randomUUID(), 1, 2)) } +
                List(2) { candidate(CurrentRow.Kind.NEW_SEASON, episode(UUID.randomUUID(), 2, 1)) } +
                List(3) { candidate(CurrentRow.Kind.NEW_MOVIE) } +
                List(1) { candidate(CurrentRow.Kind.WATCHLIST) }
        val result = CurrentRow.choose(candidates, now)
        Assert.assertEquals(8, result.items.size)
        Assert.assertEquals(4, result.items.count { it.type == BaseItemKind.EPISODE })
    }

    @Test
    fun `series fill the row when there are too few movies`() {
        val candidates =
            List(3) { candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 1, 2)) } +
                List(2) { candidate(CurrentRow.Kind.NEXT_UP, episode(UUID.randomUUID(), 1, 2)) } +
                List(2) { candidate(CurrentRow.Kind.NEW_SEASON, episode(UUID.randomUUID(), 2, 1)) } +
                List(1) { candidate(CurrentRow.Kind.NEW_MOVIE) }
        val result = CurrentRow.choose(candidates, now)
        Assert.assertEquals(8, result.items.size)
        Assert.assertEquals(7, result.items.count { it.type == BaseItemKind.EPISODE })
    }

    @Test
    fun `a whole series added at once is one new season, its first`() {
        val series = UUID.randomUUID()
        val first = episode(UUID.randomUUID(), 1, 1, series)
        val starts =
            CurrentRow.seasonStarts(
                listOf(
                    episode(UUID.randomUUID(), 3, 1, series),
                    first,
                    episode(UUID.randomUUID(), 2, 1, series),
                ),
            )
        Assert.assertEquals(listOf(first), starts)
    }

    @Test
    fun `each card says why it is in the row`() {
        val result =
            CurrentRow.choose(
                listOf(
                    candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 2, 3)),
                    candidate(CurrentRow.Kind.NEW_SEASON, episode(UUID.randomUUID(), 1, 1)),
                    candidate(CurrentRow.Kind.FILM_SERIES_NEXT),
                ),
                now,
            )
        Assert.assertEquals(
            setOf(R.string.current_note_new_episode, R.string.current_note_sequel, R.string.current_note_new_series),
            result.items.map { it.cardNote }.toSet(),
        )
    }

    @Test
    fun `a new movie is a new release for four and a half months, else new in the library`() {
        fun note(premiere: LocalDateTime) =
            CurrentRow.noteFor(candidate(CurrentRow.Kind.NEW_MOVIE, movie(daysAgo = 2, premiere = premiere)), now.toLocalDate())
        Assert.assertEquals(R.string.current_note_new_release, note(now.minusDays(120)))
        Assert.assertEquals(R.string.current_note_new_in_library, note(now.minusDays(160)))
    }

    @Test
    fun `today's pick always has a place`() {
        val candidates =
            List(3) { candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 1, 2)) } +
                List(2) { candidate(CurrentRow.Kind.NEXT_UP, episode(UUID.randomUUID(), 1, 2)) } +
                List(3) { candidate(CurrentRow.Kind.NEW_MOVIE) } +
                List(5) { candidate(CurrentRow.Kind.DISCOVER) }
        val discover = candidates.filter { it.kind == CurrentRow.Kind.DISCOVER }.map { it.item.id }
        val result = CurrentRow.choose(candidates, now)
        Assert.assertEquals(8, result.items.size)
        Assert.assertEquals(1, result.items.count { it.id in discover })
        Assert.assertEquals(4, result.items.count { it.type == BaseItemKind.EPISODE })
    }

    @Test
    fun `the watchlist and today's pick take turns, never both`() {
        val candidates =
            List(2) { candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 1, 2)) } +
                List(2) { candidate(CurrentRow.Kind.NEW_MOVIE) } +
                List(3) { candidate(CurrentRow.Kind.WATCHLIST) } +
                List(3) { candidate(CurrentRow.Kind.DISCOVER) }
        val kinds =
            listOf(now, now.plusDays(1)).map { day ->
                val shown =
                    CurrentRow
                        .choose(candidates, day)
                        .items
                        .map { it.id }
                        .toSet()
                val daily =
                    candidates.filter {
                        it.item.id in shown &&
                            it.kind in
                            setOf(
                                CurrentRow.Kind.WATCHLIST,
                                CurrentRow.Kind.DISCOVER,
                            )
                    }
                Assert.assertEquals(1, daily.size)
                daily.single().kind
            }
        Assert.assertEquals(setOf(CurrentRow.Kind.WATCHLIST, CurrentRow.Kind.DISCOVER), kinds.toSet())
    }

    @Test
    fun `many new movies give movies five places`() {
        val candidates =
            List(3) { candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 1, 2)) } +
                List(2) { candidate(CurrentRow.Kind.NEXT_UP, episode(UUID.randomUUID(), 1, 2)) } +
                List(6) { candidate(CurrentRow.Kind.NEW_MOVIE, movie(daysAgo = 2)) } +
                candidate(CurrentRow.Kind.RESUME_MOVIE) +
                candidate(CurrentRow.Kind.DISCOVER)
        val result = CurrentRow.choose(candidates, now)
        Assert.assertEquals(8, result.items.size)
        Assert.assertEquals(3, result.items.count { it.type == BaseItemKind.EPISODE })
    }

    @Test
    fun `one new series comes before next episodes, not two`() {
        val series1 = BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.SERIES)
        val series2 = BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.SERIES)
        val first = candidate(CurrentRow.Kind.NEW_SEASON, series1, daysAgo = 1)
        val second = candidate(CurrentRow.Kind.NEW_SEASON, series2, daysAgo = 2)
        val nextUp = candidate(CurrentRow.Kind.NEXT_UP, episode(UUID.randomUUID(), 1, 2), daysAgo = 1)
        val ids = CurrentRow.choose(listOf(second, nextUp, first), now).items.map { it.id }
        Assert.assertEquals(listOf(first.item.id, nextUp.item.id, second.item.id), ids)
    }

    @Test
    fun `cards far below the best of their side are left out, the best card stays`() {
        val fresh = candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 1, 2), daysAgo = 1)
        val staleNextUp = candidate(CurrentRow.Kind.NEXT_UP, episode(UUID.randomUUID(), 1, 2), daysAgo = 25)
        val movies = List(3) { candidate(CurrentRow.Kind.NEW_MOVIE, movie(daysAgo = 2)) }
        val result = CurrentRow.choose(listOf(fresh, staleNextUp) + movies, now)
        val ids = result.items.map { it.id }
        // The old next episode is too far below the new one; the new movies are 75 % but the
        // new episode, the best card, stays
        Assert.assertFalse(staleNextUp.item.id in ids)
        Assert.assertTrue(fresh.item.id in ids)
        Assert.assertEquals(4, ids.size)
    }

    @Test
    fun `an old episode just added is not a new episode`() {
        val old = episode(UUID.randomUUID(), 5, 3).copy(premiereDate = now.minusDays(400))
        val recent = episode(UUID.randomUUID(), 2, 8).copy(premiereDate = now.minusDays(3))
        Assert.assertFalse(CurrentRow.airedLately(old, now))
        Assert.assertTrue(CurrentRow.airedLately(recent, now))
        Assert.assertTrue(CurrentRow.airedLately(episode(UUID.randomUUID(), 1, 1), now))
    }

    @Test
    fun `a season premiere scores above another new episode`() {
        val premiere = candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 3, 1))
        val other = candidate(CurrentRow.Kind.NEW_EPISODE, episode(UUID.randomUUID(), 3, 4))
        Assert.assertTrue(CurrentRow.score(premiere, now) > CurrentRow.score(other, now))
    }
}
