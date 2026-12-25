package com.github.damontecres.wholphin.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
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
    /**
     * Co-stars sharing exactly the same films with the person, one entry per set of films (plugin
     * 1.18 and later; null before). A single member is an ordinary co-star
     */
    @SerialName("coStarGroups") val coStarGroups: List<CoStarGroup>? = null,
    /**
     * Directors, with co-directors of the same films as one entry titled kind "directors" (plugin
     * 1.20 and later; null before, then [directedBy] is used)
     */
    @SerialName("directorGroups") val directorGroups: List<CoStarGroup>? = null,
    /** How many films the person directed (plugin 1.21 and later) */
    @SerialName("directedFilms") val directedFilms: Int = 0,
    /** Actors the person directed in 2+ films, like [frequentCoStars] */
    @SerialName("frequentlyDirected") val frequentlyDirected: List<ConnectionPerson>? = null,
    /** The same actors, those in exactly the same films as one entry, like [coStarGroups] */
    @SerialName("directedGroups") val directedGroups: List<CoStarGroup>? = null,
    /** Collections the person keeps returning in as a director, like [themes] */
    @SerialName("directedThemes") val directedThemes: List<ConnectionTheme>? = null,
    /**
     * "tmdb" when built from whole filmographies, films outside the library included (asked for
     * with Seerr, and turned on in the plugin; 1.27 and later)
     */
    @SerialName("source") val source: String? = null,
    /** The films in the answer that the library doesn't have */
    @SerialName("outsideFilms") val outsideFilms: List<OutsideFilm>? = null,
    /** TMDb pictures of people and collections the library has no item for */
    @SerialName("outsidePictures") val outsidePictures: List<OutsidePicture>? = null,
) {
    val isEmpty: Boolean
        get() =
            directedBy.isEmpty() && reunions.isEmpty() && frequentCoStars.isEmpty() && themes.isEmpty() && directedThemes.isNullOrEmpty() &&
                coStarGroups.isNullOrEmpty() && directorGroups.isNullOrEmpty() && frequentlyDirected.isNullOrEmpty() &&
                directedGroups.isNullOrEmpty()
}

/** A film the library doesn't have, under the id the answer's items use for it */
@Serializable
data class OutsideFilm(
    @SerialName("id") val id: String,
    @SerialName("tmdb") val tmdb: Int,
    @SerialName("title") val title: String = "",
    @SerialName("released") val released: String? = null,
    /** TMDb image path */
    @SerialName("poster") val poster: String? = null,
)

/** A portrait or backdrop (TMDb image path) for a person or collection without a library item */
@Serializable
data class OutsidePicture(
    @SerialName("id") val id: String,
    @SerialName("tmdb") val tmdb: Int,
    @SerialName("path") val path: String? = null,
)

/** A director or co-star, with the films made together ([items]) */
@Serializable
data class ConnectionPerson(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    /** How many titles in the library the person acts in */
    @SerialName("libraryCount") val libraryCount: Int = 0,
    @SerialName("filmsTogether") val filmsTogether: Int = 0,
    @SerialName("items") val items: List<String> = emptyList(),
    /** For a person from Seerr, who has no picture in the library */
    @Transient val photoUrl: String? = null,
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

/** Co-stars in exactly the same [items] films with the person */
@Serializable
data class CoStarGroup(
    @SerialName("members") val members: List<ConnectionPerson> = emptyList(),
    @SerialName("filmsTogether") val filmsTogether: Int = 0,
    /** Oldest first */
    @SerialName("items") val items: List<String> = emptyList(),
    /** What to call a group of two or more */
    @SerialName("title") val title: CoStarGroupTitle? = null,
) {
    val itemIds: List<UUID> get() = items.mapNotNull { it.toUuid() }

    /** Stable across loads: the members' ids */
    val key: String get() = members.joinToString(",") { it.id ?: it.name }
}

/**
 * A group's name, worded by the app: [kind] "series" (a film series the library has as a
 * collection, [name] and its [id]), "director" (the one director of all the films) or "films"
 * ([titles] of the first one or two films) or "members" ([surnames])
 */
@Serializable
data class CoStarGroupTitle(
    @SerialName("kind") val kind: String = "films",
    @SerialName("name") val name: String? = null,
    @SerialName("id") val id: String? = null,
    @SerialName("titles") val titles: List<String>? = null,
    /** For [kind] "members" (two or three members): their surnames, in member order */
    @SerialName("surnames") val surnames: List<String>? = null,
)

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

/** An id the plugin made up from a TMDb id, for something the library doesn't have */
val UUID.isOutsideLibrary: Boolean get() = mostSignificantBits == OUTSIDE_LIBRARY_ID

private const val OUTSIDE_LIBRARY_ID = 0x5eed_7db0_0000_0000L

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
