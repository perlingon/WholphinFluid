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

    @Test
    fun shortDecadesAreReadInFull() {
        assertEquals("1980-talet", decadeForm("80-talet"))
        assertEquals("1980-talet", decadeForm("80-tal"))
        assertEquals("1970s", decadeForm("70s"))
        assertEquals("1970s", decadeForm("'70s"))
        assertEquals("2000s", decadeForm("00s"))
        assertEquals(null, decadeForm("1970s"))
        assertEquals(null, decadeForm("80"))
    }

    @Test
    fun joiningWordsAreNotWordsOfTheirOwn() {
        assertEquals(
            listOf(SearchToken("drama", false), SearchToken("komedi", false)),
            searchTokens("drama och komedi", emptySet()),
        )
        assertEquals(listOf("drama", "comedy"), searchWords("drama and comedy"))
        assertEquals(
            listOf(SearchToken("rock and roll", false)),
            searchTokens("rock and roll", emptySet(), setOf("rock and roll")),
        )
    }

    @Test
    fun aSurnameIsAPersonOnItsOwn() {
        assertEquals(listOf("examplesson", "crime"), surnameWords("70-talet Examplesson och crime"))
        assertEquals(
            listOf(SearchToken("1970s", false), SearchToken("Examplesson", true)),
            searchTokens("1970s Examplesson", setOf("examplesson")),
        )
    }
}
