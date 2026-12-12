package com.github.damontecres.wholphin.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Critics' consensus, mood, heads-up, awards and trivia for a film or series, from the Media
 * Insights server plugin (GET /MediaInsights/Items/{itemId}?language=xx). Texts come in the asked
 * language when the plugin has them; every field is optional.
 */
@Serializable
data class MediaInsights(
    @SerialName("version") val version: Int = 1,
    /** "unknown": no texts. "negative": no consensus, label, mood, heads-up or awards, but trivia. */
    @SerialName("skip") val skip: String? = null,
    /** A rare tag such as "A modern classic", shown as the consensus heading. English only */
    @SerialName("consensusLabel") val consensusLabel: String? = null,
    /** 3-5 sentences */
    @SerialName("consensus") val consensus: String? = null,
    /** About 20-25 words */
    @SerialName("consensusShort") val consensusShort: String? = null,
    /** A short plot, OMDb style, in the asked language */
    @SerialName("plotShort") val plotShort: String? = null,
    /** The full plot */
    @SerialName("plotLong") val plotLong: String? = null,
    /** From TMDb in the asked language, or the English one when [taglineLanguage] says "en" */
    @SerialName("tagline") val tagline: String? = null,
    @SerialName("taglineLanguage") val taglineLanguage: String? = null,
    @SerialName("mood") val mood: String? = null,
    @SerialName("headsup") val headsUp: String? = null,
    @SerialName("awards") val awards: String? = null,
    @SerialName("trivia") val trivia: List<String> = emptyList(),
    /** Wikipedia article the trivia comes from, credited under CC BY-SA */
    @SerialName("triviaSource") val triviaSource: String? = null,
    // Headings in the asked language
    @SerialName("moodLabel") val moodLabel: String? = null,
    @SerialName("headsupLabel") val headsUpLabel: String? = null,
    @SerialName("awardsLabel") val awardsLabel: String? = null,
    @SerialName("triviaLabel") val triviaLabel: String? = null,
    @SerialName("language") val language: String? = null,
    /** For a series, TMDb's type, such as "Miniseries" or "Scripted" */
    @SerialName("seriesType") val seriesType: String? = null,
    /** For a series that is still running or just ended: what is known about its next season */
    @SerialName("renewal") val renewal: SeriesRenewal? = null,
) {
    /** True when there is something to show. */
    val hasTexts: Boolean
        get() {
            val anyText = listOf(consensus, mood, headsUp, awards, plotShort, plotLong).any { it != null }
            return skip != "unknown" && skip != "none" && (anyText || trivia.isNotEmpty())
        }
}

/**
 * What is known about a series' next season, from the Media Insights plugin, such as "Season 3
 * confirmed as final · Filmed mid 2026 · Estimated early 2027"
 */
@Serializable
data class SeriesRenewal(
    /** Ready to show, in the asked language; left out when nothing should be shown now */
    @SerialName("line") val line: String? = null,
    /** Where it was found, such as "Source: …" */
    @SerialName("sourceLabel") val sourceLabel: String? = null,
)
