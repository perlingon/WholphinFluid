package com.github.damontecres.wholphin.ui.search

import com.github.damontecres.wholphin.ui.search.words.SearchLanguage
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SearchWordsTest {
    @Before
    fun swedishAndEnglish() {
        SearchLanguage.languageOverride = "sv"
    }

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

    @Test
    fun ellerJoinsTheWordsBesideIt() {
        val q = searchQuery("70-talet natur och Examplesson eller Jane Example", setOf("examplesson", "jane example"))
        assertTrue(q.hasOperators)
        assertEquals(
            listOf(listOf("70-talet"), listOf("natur"), listOf("examplesson", "jane example")),
            q.groups.map { group -> group.map { it.key } },
        )
        assertFalse(searchQuery("drama komedi", emptySet()).hasOperators)
    }

    @Test
    fun removingAWordTakesItsJoiningWordWithIt() {
        val q = searchQuery("drama och natur eller rymden", emptySet())
        assertEquals("drama och rymden", q.without(1))
        assertEquals("natur eller rymden", q.without(0))
        assertEquals("drama och natur", q.without(2))
        assertEquals("drama natur rymden", q.withoutOperators())
    }

    @Test
    fun aTypeWordFirstPicksTheRows() {
        assertEquals("hästar", typeFilter("serier med hästar")?.second)
        assertTrue(typeFilter("serier med hästar")!!.first.contains(BaseItemKind.SERIES))
        assertEquals("från 90-talet", typeFilter("film från 90-talet")?.second)
        assertEquals(null, typeFilter("film"))
        assertEquals(null, typeFilter("Filmer om film", setOf("filmer om film")))
        assertEquals(null, typeFilter("drama filmer"))
        val q = searchQuery("serier med hästar", emptySet())
        assertEquals(listOf("serier", "hästar"), q.tokens.map { it.key })
        assertFalse(q.hasOperators)
        assertFalse(searchQuery("film på 90-talet", emptySet()).hasOperators)
    }

    @Test
    fun theUsersListsAreOneWordOfTheSearch() {
        val q = searchQuery("skräck i min lista", emptySet())
        assertEquals(listOf("skräck", "i min lista"), q.tokens.map { it.key })
        assertTrue(q.hasOperators)
        assertEquals(UserList.WATCHLIST, userList("i min lista"))
        assertEquals(UserList.FAVORITES, userList("i mina favoriter"))
        assertEquals(UserList.FAVORITES, userList("my favorites"))
        assertEquals(listOf("favoriter"), searchQuery("favoriter", emptySet()).tokens.map { it.key })
        assertEquals(null, userList("lista"))
    }

    @Test
    fun releaseYearsLeftAloneKeepTheirMeaning() {
        val q = searchQuery("Examplesson på 90-talet", setOf("examplesson"))
        assertEquals("släppt på 90-talet", q.without(0))
        assertEquals(1990..1999, releaseYears("släppt på 90-talet"))
        assertEquals("released in the 90s", searchQuery("Examplesson in the 90s", setOf("examplesson")).without(0))
    }

    @Test
    fun aRequiredWordInAnEllerGroupIsNeededOnItsOwn() {
        val q = searchQuery("Examplesson eller Jane Example", setOf("examplesson", "jane example"))
        assertEquals(
            listOf(listOf("examplesson", "jane example"), listOf("examplesson")),
            q.neededGroups(emptySet(), setOf("examplesson")).map { group -> group.map { it.key } },
        )
        val and = searchQuery("drama och natur", emptySet())
        assertEquals(
            listOf(listOf("drama")),
            and.neededGroups(setOf("natur"), setOf("drama")).map { group -> group.map { it.key } },
        )
    }

    @Test
    fun scifiIsScienceFiction() {
        assertEquals("Science Fiction", labelForm("Scifi"))
        assertEquals("Science Fiction", labelForm("sci-fi"))
        assertEquals("Science Fiction", labelForm("Syfy"))
        assertEquals("romcom", labelForm("Romkom"))
        val q = searchQuery("sci fi 80-talet", emptySet())
        assertEquals(listOf("sci fi", "80-talet"), q.tokens.map { it.key })
        assertEquals("Science Fiction", labelForm(q.tokens.first().text))
        assertEquals("1980-talet", labelForm("80-talet"))
        assertEquals("drama", labelForm("drama"))
    }

    @Test
    fun releasePhrasesAreYearsNotTags() {
        val q = searchQuery("drama gjord på 90-talet och natur", emptySet())
        assertEquals(listOf("drama", "gjord på 90-talet", "natur"), q.tokens.map { it.key })
        assertEquals(1990..1999, releaseYears("gjord på 90-talet"))
        assertEquals(1990..1999, releaseYears("made in the 90s"))
        assertEquals(1994..1994, releaseYears("släppt 1994"))
        assertEquals(1990..1999, releaseYears("kom ut på 90-talet"))
        assertEquals(1980..1989, releaseYears("came out in the 80s"))
        assertEquals(2000..2009, releaseYears("gjorda på 2000-talet"))
        assertEquals(null, releaseYears("90-talet"))
        assertEquals(2024, bareYear("2024"))
        assertEquals(2024..2026, releaseYears("2024 till 2026"))
        assertEquals(2024..2026, releaseYears("2024-2026"))
        assertEquals(1990..1995, releaseYears("mellan 1990 och 1995"))
        assertEquals(1980..1999, releaseYears("released between the 80s and 90s"))
        assertEquals(1993..1996, releaseYears("från 93 till 96"))
        assertEquals(null, releaseYears("80-talet till 90-talet"))
        assertEquals(listOf("drama", "2024 till 2026"), searchQuery("drama 2024 till 2026", emptySet()).tokens.map { it.key })
        assertEquals(null, bareYear("1492"))
        assertEquals(null, bareYear("90"))
        assertEquals(1982..1982, releaseYears("från 1982"))
        assertEquals(1993..1993, releaseYears("Från 93"))
        assertEquals(2004..2004, releaseYears("released in '04"))
        assertEquals(1980..1989, releaseYears("från 80-talet"))
        assertEquals(1990..1999, releaseYears("from the 90s"))
        assertEquals(1993..1993, releaseYears("released in 1993"))
        assertEquals(1990..1999, releaseYears("released in the 90s"))
        assertEquals(listOf("från", "rymden"), searchQuery("från rymden", emptySet()).tokens.map { it.key })
        assertEquals(listOf("gjord", "drama"), searchQuery("gjord drama", emptySet()).tokens.map { it.key })
    }

    @Test
    fun settingPhrasesAreTheDecadeTag() {
        assertEquals("1990-talet", labelForm("utspelar sig på 90-talet"))
        assertEquals("1990s", labelForm("set in the 90s"))
        assertEquals("1980s", labelForm("takes place in the 80s"))
        val q = searchQuery("set in the 80s or 90s", emptySet())
        assertEquals(listOf(listOf("set in the 80s", "90s")), q.groups.map { group -> group.map { it.key } })
        assertEquals(null, releaseYears("set in the 80s"))
    }

    @Test
    fun yearsAfterAPersonAreTheirReleaseYearsAndBothAreNeeded() {
        val q = searchQuery("Examplesson på 90-talet", setOf("examplesson"))
        assertTrue(q.hasOperators)
        assertEquals(listOf(listOf("examplesson"), listOf("på 90-talet")), q.groups.map { group -> group.map { it.key } })
        assertEquals(1990..1999, releaseYears("på 90-talet"))
        assertEquals("Examplesson på 90-talet", q.text())
        assertEquals("släppt på 90-talet", q.without(0))
        // After any word, and at the start stays as written
        assertEquals(listOf("drama", "på 90-talet"), searchQuery("drama på 90-talet", emptySet()).tokens.map { it.key })
        assertEquals(listOf("på", "90-talet"), searchQuery("på 90-talet", emptySet()).tokens.map { it.key })
    }

    @Test
    fun yearsBeforeTheLibraryAreWhenAStoryIsSet() {
        assertEquals(null, releaseYears("på 1900-talet"))
        assertEquals("20th century", labelForm("på 1900-talet"))
        assertEquals(1900..1999, releaseYears("gjord på 1900-talet"))
        EarliestRelease = 1920
        try {
            assertEquals(null, releaseYears("på 1800-talet"))
            assertEquals("19th century", labelForm("på 1800-talet"))
            assertEquals("19th century", labelForm("1800-talet"))
            assertEquals("11th century", labelForm("1000s"))
            assertEquals("1st century", centuryTag("0000-talet"))
            assertEquals("1800s", centuryYears("19th century"))
            assertEquals(1990..1999, releaseYears("på 90-talet"))
            assertEquals(listOf("kärlek", "på 1800-talet"), searchQuery("kärlek på 1800-talet", emptySet()).tokens.map { it.key })
        } finally {
            EarliestRelease = null
        }
    }

    @Test
    fun emojiAreTakenOutOfNames() {
        assertEquals("Places", withoutEmoji("\uD83C\uDF0D Places"))
        assertEquals("Boats and ships", withoutEmoji("Boats \u26F5\uFE0F and ships"))
        assertEquals("Plain name", withoutEmoji("Plain name"))
    }

    @Test
    fun aPersonInSomethingNeedsBoth() {
        val q = searchQuery("Jane Example i julfilm", setOf("jane example"))
        assertEquals(listOf("Jane Example", "julfilm"), q.tokens.map { it.text })
        assertTrue(q.hasOperators)
    }
}
