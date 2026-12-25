package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.data.model.ConnectionPerson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class SeerrConnectionsBuilderTest {
    private val self = TmdbPerson(1, "Self Person")
    private val director = TmdbPerson(2, "Dana Director")
    private val anna = TmdbPerson(3, "Anna Alpha")
    private val bo = TmdbPerson(4, "Bo Beta")
    private val cleo = TmdbPerson(5, "Cleo Gamma")

    private fun film(
        id: Int,
        vararg cast: TmdbPerson,
        directors: List<TmdbPerson> = listOf(director),
        collection: Int? = null,
    ) = TmdbFilm(
        id = id,
        releaseDate = LocalDate.of(2000 + id, 1, 1),
        title = "Film $id",
        directors = directors,
        cast = cast.toList(),
        collectionId = collection,
        collectionName = collection?.let { "Example Collection" },
    )

    private fun build(
        acted: List<TmdbFilm>,
        directed: List<TmdbFilm> = emptyList(),
    ) = SeerrConnectionsBuilder.build(ConnectionPerson(name = self.name), self.id, acted, directed)

    @Test
    fun `Only people on two or more films count, never the person themself`() {
        val result =
            build(
                listOf(
                    film(1, self, anna, bo, directors = listOf(director, self)),
                    film(2, self, anna, directors = listOf(director, self)),
                ),
            )
        assertEquals(listOf("Anna Alpha"), result.frequentCoStars.map { it.name })
        assertEquals(listOf("Dana Director"), result.directedBy.map { it.name })
        assertEquals(listOf(tmdbUuid(1), tmdbUuid(2)), result.directedBy.single().itemIds)
    }

    @Test
    fun `Co-stars in the same films are one group, named by series first`() {
        val result =
            build(
                listOf(
                    film(1, anna, bo, cleo, collection = 9),
                    film(2, anna, bo, cleo, collection = 9),
                    film(3, cleo),
                ),
            )
        val groups = result.coStarGroups.orEmpty()
        val group = groups.single { it.members.size > 1 }
        // Cleo is in all of the group's films and one more: joins it and keeps an own entry
        assertEquals(listOf("Anna Alpha", "Bo Beta", "Cleo Gamma"), group.members.map { it.name })
        assertEquals("series", group.title?.kind)
        assertEquals("Example", group.title?.name)
        assertEquals(3, groups.single { it.members.size == 1 }.filmsTogether)
        assertEquals(2, result.themes.single().films)
    }

    @Test
    fun `Directors sharing a surname are one entry`() {
        val joel = TmdbPerson(6, "Joe Example")
        val ethan = TmdbPerson(7, "Eve Example")
        val result =
            build(
                listOf(
                    film(1, directors = listOf(joel, ethan)),
                    film(2, directors = listOf(joel, ethan)),
                ),
            )
        assertEquals(
            "Joe & Eve Example",
            result.directorGroups
                .orEmpty()
                .single()
                .title
                ?.name,
        )
    }

    @Test
    fun `TMDB ids survive the stand-in ids, and library ids aren't mistaken for them`() {
        assertEquals(1234, tmdbUuid(1234).tmdbId)
        assertNull(UUID.fromString("0123abcd-0123-4abc-8abc-0123456789ab").tmdbId)
    }
}
