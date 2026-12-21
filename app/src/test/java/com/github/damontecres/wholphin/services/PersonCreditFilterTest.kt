package com.github.damontecres.wholphin.services

import org.junit.Assert.assertEquals
import org.junit.Test

class PersonCreditFilterTest {
    private fun cast(
        id: Int,
        character: String = "Someone",
        mediaType: String = "movie",
        votes: Int = 500,
        genres: List<Int> = emptyList(),
    ) = PersonCredit(
        id = id,
        mediaType = mediaType,
        department = PersonCreditFilter.ACTING,
        job = null,
        character = character,
        genreIds = genres,
        voteCount = votes,
        adult = false,
        value = id,
    )

    private fun crew(
        id: Int,
        department: String,
        job: String,
        mediaType: String = "movie",
        votes: Int = 500,
    ) = PersonCredit(
        id = id,
        mediaType = mediaType,
        department = department,
        job = job,
        character = null,
        genreIds = emptyList(),
        voteCount = votes,
        adult = false,
        value = id,
    )

    private fun ids(credits: List<PersonCredit<Int>>) = credits.map { it.value }

    @Test
    fun `actor keeps only acting credits`() {
        val credits =
            listOf(
                cast(1),
                cast(2),
                crew(3, "Production", "Producer"),
                crew(4, "Directing", "Director"),
            )
        assertEquals(listOf(1, 2), ids(PersonCreditFilter.filter(credits, "Acting")))
    }

    @Test
    fun `director keeps only main directing jobs`() {
        val credits =
            listOf(
                cast(1),
                crew(2, "Directing", "Director"),
                crew(3, "Directing", "Second Unit Director"),
                crew(4, "Writing", "Screenplay"),
            )
        assertEquals(listOf(2), ids(PersonCreditFilter.filter(credits, "Directing")))
    }

    @Test
    fun `self appearances, talk shows and minor titles are dropped`() {
        val credits =
            listOf(
                cast(1),
                cast(2, character = "Himself"),
                cast(3, character = "Self - Guest", mediaType = "tv"),
                cast(4, mediaType = "tv", genres = listOf(10767)),
                cast(5, votes = 2),
                cast(6, character = "Herself (archive footage)"),
                cast(7, character = "Selfridge"),
            )
        assertEquals(listOf(1, 7), ids(PersonCreditFilter.filter(credits, "Acting")))
    }

    @Test
    fun `unknown department falls back to the one with most titles`() {
        val credits =
            listOf(
                cast(1),
                crew(2, "Directing", "Director"),
                crew(3, "Directing", "Director"),
            )
        assertEquals(listOf(2, 3), ids(PersonCreditFilter.filter(credits, null)))
    }

    @Test
    fun `never filters down to nothing`() {
        val credits = listOf(cast(1, votes = 1), cast(2, votes = 3))
        assertEquals(listOf(1, 2), ids(PersonCreditFilter.filter(credits, "Acting")))
    }

    @Test
    fun `movie and tv with the same id are both kept`() {
        val credits = listOf(cast(1), cast(1, mediaType = "tv"), cast(1))
        assertEquals(2, PersonCreditFilter.filter(credits, "Acting").size)
    }

    @Test
    fun `actor who directs enough gets a second group`() {
        val credits =
            listOf(
                cast(1),
                cast(2),
                crew(3, "Directing", "Director"),
                crew(4, "Directing", "Director"),
                crew(5, "Directing", "Director"),
                crew(6, "Production", "Executive Producer"),
                crew(7, "Production", "Executive Producer"),
                crew(8, "Production", "Executive Producer"),
                crew(9, "Production", "Executive Producer"),
            )
        val groups = PersonCreditFilter.groups(credits, "Acting")
        assertEquals(listOf("Acting", "Directing"), groups.map { it.first })
        assertEquals(listOf(3, 4, 5), ids(groups[1].second))
    }

    @Test
    fun `too few titles in another department give no second group`() {
        val credits = listOf(cast(1), cast(2), crew(3, "Directing", "Director"), crew(4, "Directing", "Director"))
        assertEquals(listOf("Acting"), PersonCreditFilter.groups(credits, "Acting").map { it.first })
    }
}
