package com.github.damontecres.wholphin.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * "Library connections" for a person page, from the Media Insights server plugin
 * (GET /MediaInsights/Persons/{personId}/Connections): the directors the person has acted for, their
 * films sorted by recurring co-stars, frequent co-stars and the collections they keep turning up in.
 * Acting credits only. Ids are kept as text and read with [toUuid], so one odd id can't break the rest
 */
@Serializable
data class PersonConnections(
    @SerialName("person") val person: ConnectionPerson? = null,
    /** Films and shows the person acts in, as the plugin counts them */
    @SerialName("films") val films: Int = 0,
    @SerialName("shows") val shows: Int = 0,
    @SerialName("directedBy") val directedBy: List<ConnectionPerson> = emptyList(),
    @SerialName("reunions") val reunions: List<ConnectionFilm> = emptyList(),
    @SerialName("frequentCoStars") val frequentCoStars: List<ConnectionPerson> = emptyList(),
    @SerialName("themes") val themes: List<ConnectionTheme> = emptyList(),
) {
    val isEmpty: Boolean
        get() = directedBy.isEmpty() && reunions.isEmpty() && frequentCoStars.isEmpty() && themes.isEmpty()
}

/** A director or co-star, with the films made together ([items]) */
@Serializable
data class ConnectionPerson(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    /** How many titles in the library the person acts in */
    @SerialName("libraryCount") val libraryCount: Int = 0,
    @SerialName("filmsTogether") val filmsTogether: Int = 0,
    @SerialName("items") val items: List<String> = emptyList(),
) {
    val uuid: UUID? get() = id.toUuid()
    val itemIds: List<UUID> get() = items.mapNotNull { it.toUuid() }
}

/** One of the person's films, with the actors in it that the library has more of */
@Serializable
data class ConnectionFilm(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String = "",
    @SerialName("year") val year: Int? = null,
    @SerialName("recurringCoStars") val recurringCoStars: List<ConnectionPerson> = emptyList(),
) {
    val uuid: UUID? get() = id.toUuid()
}

/** A collection the person keeps turning up in: [films] of its [collectionSize] titles ([items]) */
@Serializable
data class ConnectionTheme(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String = "",
    @SerialName("films") val films: Int = 0,
    @SerialName("collectionSize") val collectionSize: Int = 0,
    @SerialName("items") val items: List<String> = emptyList(),
) {
    val uuid: UUID? get() = id.toUuid()
    val itemIds: List<UUID> get() = items.mapNotNull { it.toUuid() }
}

/** Reads both "0123abcd-…" and the dashless form Jellyfin also uses */
fun String?.toUuid(): UUID? {
    if (this.isNullOrBlank()) return null
    val text =
        if (length == 32 && !contains('-')) {
            "${substring(0, 8)}-${substring(8, 12)}-${substring(12, 16)}-${substring(16, 20)}-${substring(20)}"
        } else {
            this
        }
    return try {
        UUID.fromString(text)
    } catch (ex: IllegalArgumentException) {
        null
    }
}
