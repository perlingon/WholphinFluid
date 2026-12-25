package com.github.damontecres.wholphin.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonConnectionsOutsideTest {
    @Test
    fun `Films outside the library are told apart by their stand-in ids`() {
        val answer =
            Json { ignoreUnknownKeys = true }.decodeFromString<PersonConnections>(
                """
                {"source":"tmdb",
                 "outsideFilms":[{"id":"5eed7db0-0000-0000-0000-0000000004d2","tmdb":1234,"title":"Example"}],
                 "frequentCoStars":[{"id":"0123abcd01234abc8abc0123456789ab","name":"Pat","filmsTogether":2,
                   "items":["5eed7db0-0000-0000-0000-0000000004d2"]}]}
                """.trimIndent(),
            )
        val coStar = answer.frequentCoStars.single()
        assertTrue(coStar.itemIds.single().isOutsideLibrary)
        assertFalse(coStar.uuid!!.isOutsideLibrary)
        assertEquals(
            coStar.itemIds.single(),
            answer.outsideFilms
                ?.single()
                ?.id
                .toUuid(),
        )
    }
}
