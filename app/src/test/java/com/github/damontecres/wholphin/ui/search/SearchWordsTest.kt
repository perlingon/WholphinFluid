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
}
