package com.github.damontecres.wholphin.services

/**
 * One credit of a person (from TMDB combined credits via Seerr), reduced to the fields that
 * [PersonCreditFilter] needs. [job] is null for acting credits.
 */
data class PersonCredit<T>(
    val id: Int,
    val mediaType: String?,
    val department: String,
    val job: String?,
    val character: String?,
    val genreIds: List<Int>,
    val voteCount: Int,
    val adult: Boolean,
    val value: T,
)

/**
 * Picks the credits that show what a person is mainly known for, so that a person's discover
 * list is not flooded with producer credits, talk show visits, shorts and specials.
 *
 * - Only credits from the person's main department are kept (TMDB `known_for_department`, or the
 *   department with the most credits when that is missing): actors get acting credits only,
 *   directors get their directing credits, and so on.
 * - Within crew departments, only the main jobs count (Director, not Assistant Director).
 * - Self appearances, archive footage, talk shows, news, reality TV and adult titles are removed.
 * - Titles with very few votes are removed, which catches most shorts, specials and other minor
 *   titles (the credits answer has no runtime).
 *
 * If filtering would leave nothing, it falls back to a less strict list so that the page never
 * goes empty just because of the filter.
 */
object PersonCreditFilter {
    const val ACTING = "Acting"

    /** Minimum TMDB vote count for a title to be shown */
    const val MIN_VOTES = 10

    /** TMDB TV genres: News, Reality, Talk */
    private val EXCLUDED_TV_GENRES = setOf(10763, 10764, 10767)

    private val SELF_CHARACTER =
        Regex(
            """\b(himself|herself|themselves|themself|self)\b|archive footage""",
            RegexOption.IGNORE_CASE,
        )

    /** Main jobs per crew department; departments not listed keep all their jobs */
    private val MAIN_JOBS =
        mapOf(
            "Directing" to setOf("Director", "Co-Director"),
            "Writing" to
                setOf(
                    "Screenplay",
                    "Writer",
                    "Story",
                    "Original Story",
                    "Author",
                    "Novel",
                    "Teleplay",
                    "Characters",
                    "Creator",
                ),
            "Production" to setOf("Producer", "Executive Producer"),
            "Sound" to setOf("Original Music Composer", "Music", "Composer"),
            "Camera" to setOf("Director of Photography", "Cinematography"),
            "Editing" to setOf("Editor"),
            "Art" to setOf("Production Design", "Production Designer"),
            "Costume & Make-Up" to setOf("Costume Design", "Costume Designer"),
            "Visual Effects" to setOf("Visual Effects Supervisor"),
            "Crew" to setOf("Stunt Coordinator"),
        )

    /**
     * Departments that can get a second row of their own, such as an actor who also directs.
     * Producer and other crew credits are left out: they are too often side jobs
     */
    private val SECOND_DEPARTMENTS =
        setOf(
            ACTING,
            "Directing",
            "Writing",
            "Sound",
            "Camera",
            "Editing",
            "Art",
            "Costume & Make-Up",
            "Visual Effects",
        )

    /** A second department needs at least this many titles to get a row */
    const val MIN_SECOND_TITLES = 3

    /**
     * @param knownForDepartment the person's main department from TMDB, if known
     * @return the filtered credits, de-duplicated by media type and id, in the input order
     */
    fun <T> filter(
        credits: List<PersonCredit<T>>,
        knownForDepartment: String?,
    ): List<PersonCredit<T>> {
        if (credits.isEmpty()) return credits
        return filterDepartment(credits, mainDepartment(credits, knownForDepartment), strict = false)
    }

    /**
     * The person's credits in up to two groups: their main department first (as [filter]), then
     * the other department with the most titles, if it has at least [MIN_SECOND_TITLES] and is one
     * of [SECOND_DEPARTMENTS]
     *
     * @return pairs of department and its credits
     */
    fun <T> groups(
        credits: List<PersonCredit<T>>,
        knownForDepartment: String?,
    ): List<Pair<String, List<PersonCredit<T>>>> {
        if (credits.isEmpty()) return emptyList()
        val main = mainDepartment(credits, knownForDepartment)
        val first = main to filterDepartment(credits, main, strict = false)
        val second =
            credits
                .map { it.department }
                .distinct()
                .filter { it != main && it in SECOND_DEPARTMENTS }
                .map { it to filterDepartment(credits, it, strict = true) }
                .filter { it.second.size >= MIN_SECOND_TITLES }
                .maxByOrNull { it.second.size }
        return listOfNotNull(first.takeIf { it.second.isNotEmpty() }, second)
    }

    private fun mainDepartment(
        credits: List<PersonCredit<*>>,
        knownForDepartment: String?,
    ): String =
        knownForDepartment?.takeIf { dep -> credits.any { it.department == dep } }
            ?: mainDepartment(credits)

    /**
     * A department's credits: main jobs only, relevant and not minor. Not [strict], it falls back
     * to a less strict list rather than leave nothing
     */
    private fun <T> filterDepartment(
        credits: List<PersonCredit<T>>,
        department: String,
        strict: Boolean,
    ): List<PersonCredit<T>> {
        val inDepartment = credits.filter { it.department == department }
        val mainJobs = MAIN_JOBS[department]
        val mainJob =
            if (mainJobs != null && department != ACTING) {
                inDepartment.filter { it.job in mainJobs }.let { if (strict) it else it.ifEmpty { inDepartment } }
            } else {
                inDepartment
            }
        val relevant = mainJob.filter { isRelevant(it) }
        val notMinor = relevant.filter { it.voteCount >= MIN_VOTES }
        val result = if (strict) notMinor else notMinor.ifEmpty { relevant }.ifEmpty { mainJob }
        return result.distinctBy { it.mediaType to it.id }
    }

    /** The department with the most distinct titles */
    fun mainDepartment(credits: List<PersonCredit<*>>): String =
        credits
            .groupBy { it.department }
            .maxBy { (_, list) -> list.distinctBy { it.mediaType to it.id }.size }
            .key

    /** An appearance as oneself or in archive footage rather than a part */
    fun isSelf(character: String?): Boolean = character != null && SELF_CHARACTER.containsMatchIn(character)

    private fun isRelevant(credit: PersonCredit<*>): Boolean {
        if (credit.adult) return false
        if (isSelf(credit.character)) return false
        if (credit.mediaType == "tv" && credit.genreIds.any { it in EXCLUDED_TV_GENRES }) return false
        return true
    }
}
