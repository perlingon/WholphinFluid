package com.github.damontecres.wholphin.ui.search.words

import java.util.Locale

/**
 * The words a search is read by in one language: words joining others, ways of saying when a
 * title came out or when its story is set, how decades are written and common short forms of
 * genres and tags. English is always used, plus the device's language when there is a file for
 * it (see [forLanguage]). To add a language, add a file like [Swedish] and list it in [Languages]
 */
internal data class SearchLanguage(
    /** Words that join others and make both needed: "drama and comedy" */
    val and: Set<String> = emptySet(),
    /** Words that join others and need one of them: "nature or space" */
    val or: Set<String> = emptySet(),
    /** Ways of saying a title came out, before a year or decade ("made", "came out") */
    val releaseVerbs: List<String> = emptyList(),
    /** Ways of saying when a story is set, before a decade ("set", "takes place") */
    val settingVerbs: List<String> = emptyList(),
    /** Words that may follow those ways ("in", "during") */
    val prepositions: Set<String> = emptySet(),
    /** Words that may stand before a decade ("the") */
    val articles: Set<String> = emptySet(),
    /** Words before a span of years ("between 1990 and 1995") */
    val between: Set<String> = emptySet(),
    /** Words between the years of a span ("2024 to 2026") */
    val spanWords: Set<String> = emptySet(),
    /**
     * Endings of a decade as written (lower case), each with the ending its decade tag has:
     * "s" → "s" ("90s" is the "1990s" tag)
     */
    val decadeEndings: Map<String, String> = emptyMap(),
    /** Short forms of a genre or tag (lower case), each with the genre or tag it stands for */
    val shortForms: Map<String, String> = emptyMap(),
    /** Ways of saying the user's watchlist ("on my list"), lower case */
    val watchlist: Set<String> = emptySet(),
    /** Ways of saying the user's favourites ("my favorites"), lower case */
    val favorites: Set<String> = emptySet(),
    /**
     * Words first in a search that say what kind of titles it is for ("movies from the 90s"),
     * lower case, each with "movie", "series" or "episode"
     */
    val types: Map<String, String> = emptyMap(),
    /** Words that may follow those ("shows with horses"), left out of the search */
    val typeJoins: Set<String> = emptySet(),
    /**
     * Words (lower case, whole words) a genre or tag mustn't have to be used in the search's
     * random examples, even when the library has it
     */
    val hintBlocklist: Set<String> = emptySet(),
) {
    operator fun plus(other: SearchLanguage) =
        SearchLanguage(
            and = and + other.and,
            or = or + other.or,
            releaseVerbs = releaseVerbs + other.releaseVerbs,
            settingVerbs = settingVerbs + other.settingVerbs,
            prepositions = prepositions + other.prepositions,
            articles = articles + other.articles,
            between = between + other.between,
            spanWords = spanWords + other.spanWords,
            decadeEndings = decadeEndings + other.decadeEndings,
            shortForms = shortForms + other.shortForms,
            watchlist = watchlist + other.watchlist,
            favorites = favorites + other.favorites,
            types = types + other.types,
            typeJoins = typeJoins + other.typeJoins,
            hintBlocklist = hintBlocklist + other.hintBlocklist,
        )

    val joinWords: Set<String> by lazy { and + or }
    val releaseRuns: List<List<String>> by lazy { releaseVerbs.map { it.split(" ") } }
    val settingRuns: List<List<String>> by lazy { settingVerbs.map { it.split(" ") } }

    /** Single words of those ways, never read as a surname */
    val phraseWords: Set<String> by lazy { (releaseRuns + settingRuns).flatten().toSet() }

    private val endings by lazy {
        decadeEndings.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    }

    /** A decade with two digits: "80-talet", "70s", "'70s" */
    val shortDecade: Regex by lazy { Regex("^'?(\\d{2})($endings)$", RegexOption.IGNORE_CASE) }

    /** A year, or a decade in full: "1994", "1990s" */
    val fullYears: Regex by lazy { Regex("^(\\d{4})($endings)?$", RegexOption.IGNORE_CASE) }

    companion object {
        private val Languages = mapOf("en" to English, "sv" to Swedish)

        /** English, plus [language] (ISO 639-1) when there is a file for it */
        fun forLanguage(language: String): SearchLanguage = Languages[language]?.takeIf { it !== English }?.let { English + it } ?: English

        /** For tests: the language to use instead of the device's */
        @Volatile
        var languageOverride: String? = null

        @Volatile
        private var cached: Pair<String, SearchLanguage>? = null

        /** The words in use: English and the device's language */
        val active: SearchLanguage
            get() {
                val language = languageOverride ?: Locale.getDefault().language
                cached?.takeIf { it.first == language }?.let { return it.second }
                return forLanguage(language).also { cached = language to it }
            }
    }
}
