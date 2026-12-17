package com.github.damontecres.wholphin.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchWordsTest {
    @Test
    fun splitsAtSpacesAndCommas() {
        assertEquals(listOf("snow", "western", "train"), searchWords(" snow, western  train "))
        assertEquals(listOf("snow", "train"), searchWords("snow Snow train"))
    }

    @Test
    fun oneWordGivesNoWords() {
        assertEquals(emptyList<String>(), searchWords(" snow "))
    }

    @Test
    fun wholeWordsOnly() {
        assertTrue(wholeWords("snow").containsMatchIn("Snow Day"))
        assertTrue(wholeWords("snow day").containsMatchIn("A snow day"))
        assertFalse(wholeWords("sno").containsMatchIn("Snow Day"))
        assertFalse(wholeWords("snow").containsMatchIn("Snowfall"))
    }

    @Test
    fun replacesOnlyTheWordBeingTyped() {
        assertEquals("snow", currentWord("winter, snow"))
        assertEquals("", currentWord("snow "))
        assertEquals("winter snowfall ", replaceCurrentWord("winter sno", "snowfall"))
        assertEquals("winter,snowfall ", replaceCurrentWord("winter,sno", "snowfall"))
        assertEquals("snowfall ", replaceCurrentWord("", "snowfall"))
    }

    @Test
    fun aPersonsNameIsOneWord() {
        val people = setOf("jane example", "ann lee berg")
        assertEquals(
            listOf(SearchToken("western", false), SearchToken("Jane Example", true), SearchToken("horse", false)),
            searchTokens("western Jane Example horse", people),
        )
        assertEquals(listOf(SearchToken("Ann Lee Berg", true)), searchTokens("Ann Lee Berg", people))
        assertEquals(listOf(SearchToken("Jane", false), SearchToken("west", false)), searchTokens("Jane west", people))
    }

    @Test
    fun namesAreLookedUpInRunsOfTwoOrThreeWords() {
        assertEquals(listOf("a b", "b c", "a b c"), nameRuns("A b, c"))
        assertEquals(emptyList<String>(), nameRuns("single"))
    }

    @Test
    fun aTagOfSeveralWordsIsOneWord() {
        assertEquals(
            listOf(SearchToken("based on true story", false), SearchToken("crime", false)),
            searchTokens("based on true story crime", emptySet(), setOf("based on true story")),
        )
    }
}
