package com.github.damontecres.wholphin.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Critics' consensus, mood, heads-up, awards and trivia for a film or series,
 * from the Media Insights server plugin (GET /MediaInsights/Items/{itemId}).
 */
@Serializable
data class MediaInsights(
    @SerialName("version") val version: Int = 1,
    @SerialName("generated") val generated: String? = null,
    @SerialName("model") val model: String? = null,
    /** "negative" or "unknown" when the plugin wrote no texts for this title. */
    @SerialName("skip") val skip: String? = null,
    /** "reappraised", "cult favourite" or "ended early". */
    @SerialName("label") val label: String? = null,
    @SerialName("consensus") val consensus: String? = null,
    @SerialName("mood") val mood: String? = null,
    @SerialName("headsup") val headsUp: String? = null,
    @SerialName("awards") val awards: String? = null,
    @SerialName("trivia") val trivia: List<String> = emptyList(),
) {
    /** True when there is something to show. */
    val hasTexts: Boolean
        get() = skip == null && (consensus != null || mood != null || awards != null || trivia.isNotEmpty())
}
