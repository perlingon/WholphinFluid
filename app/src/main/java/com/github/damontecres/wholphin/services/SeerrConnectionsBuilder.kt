package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.data.model.CoStarGroup
import com.github.damontecres.wholphin.data.model.CoStarGroupTitle
import com.github.damontecres.wholphin.data.model.ConnectionPerson
import com.github.damontecres.wholphin.data.model.ConnectionTheme
import com.github.damontecres.wholphin.data.model.PersonConnections
import java.time.LocalDate
import java.util.UUID

/** A person on a TMDB film */
data class TmdbPerson(
    val id: Int,
    val name: String,
    val photoUrl: String? = null,
)

/** One film with what connections are made from. [collectionId] is TMDB's film series */
data class TmdbFilm(
    val id: Int,
    val releaseDate: LocalDate?,
    val title: String,
    val directors: List<TmdbPerson>,
    // In billing order
    val cast: List<TmdbPerson>,
    val collectionId: Int? = null,
    val collectionName: String? = null,
)

// Marks the ids made up from TMDB ids, so they can't be mistaken for library ids
private const val TMDB_ID_MARK = 0x5eed_7db0_0000_0000L

/** A stand-in library id for a TMDB person, film or collection */
fun tmdbUuid(id: Int): UUID = UUID(TMDB_ID_MARK, id.toLong())

/** The TMDB id behind a [tmdbUuid], or null for a library id */
val UUID.tmdbId: Int? get() = if (mostSignificantBits == TMDB_ID_MARK) leastSignificantBits.toInt() else null

/**
 * The person page's connections worked out from TMDB films, in the same shape as the Media
 * Insights plugin's and by its rules: two or more films together, films in the library or not
 */
object SeerrConnectionsBuilder {
    /** Only this many of a film's cast count, to leave out extras and bit parts */
    const val CAST_LIMIT = 20
    private const val MIN_TOGETHER = 2
    private const val MAX_PEOPLE = 20
    private const val MAX_GROUP_MEMBERS_TITLE = 3

    /**
     * @param self the page's person
     * @param acted films the person acts in
     * @param directed films the person directed
     * @return the connections; a theme's collectionSize is 0, to be filled in by the caller
     */
    fun build(
        self: ConnectionPerson,
        selfTmdbId: Int,
        acted: List<TmdbFilm>,
        directed: List<TmdbFilm>,
    ): PersonConnections {
        val actedFilms = acted.distinctBy { it.id }
        val directedFilms = directed.distinctBy { it.id }
        val directors = together(actedFilms, selfTmdbId) { it.directors }
        val coStars = together(actedFilms, selfTmdbId) { it.cast.take(CAST_LIMIT) }
        val actorsDirected = together(directedFilms, selfTmdbId) { it.cast.take(CAST_LIMIT) }
        return PersonConnections(
            person = self,
            films = actedFilms.size,
            directedBy = directors.map { it.toConnection() },
            directorGroups = directorGroups(directors),
            frequentCoStars = coStars.map { it.toConnection() },
            coStarGroups = coStarGroups(coStars),
            themes = themes(actedFilms),
            directedFilms = directedFilms.size,
            frequentlyDirected = actorsDirected.map { it.toConnection() },
            directedGroups = coStarGroups(actorsDirected),
            directedThemes = themes(directedFilms),
        )
    }

    private data class Together(
        val person: TmdbPerson,
        /** Oldest first */
        val films: List<TmdbFilm>,
    ) {
        val filmIds = films.map { it.id }.toSet()

        fun toConnection() =
            ConnectionPerson(
                id = tmdbUuid(person.id).toString(),
                name = person.name,
                filmsTogether = films.size,
                items = films.map { tmdbUuid(it.id).toString() },
                photoUrl = person.photoUrl,
            )
    }

    /** People on at least two of the films, most films first, then the latest shared film */
    private fun together(
        films: List<TmdbFilm>,
        selfTmdbId: Int,
        people: (TmdbFilm) -> List<TmdbPerson>,
    ): List<Together> =
        films
            .sortedBy { it.releaseDate ?: LocalDate.MAX }
            .flatMap { film -> people(film).distinctBy { it.id }.map { it to film } }
            .filter { it.first.id != selfTmdbId }
            .groupBy { it.first.id }
            .values
            .filter { it.size >= MIN_TOGETHER }
            .map { pairs -> Together(pairs.first().first, pairs.map { it.second }) }
            .sortedWith(
                compareByDescending<Together> { it.films.size }
                    .thenByDescending { it.films.last().releaseDate ?: LocalDate.MIN }
                    .thenBy { it.person.name },
            ).take(MAX_PEOPLE)

    private fun group(
        members: List<Together>,
        films: List<TmdbFilm>,
        title: CoStarGroupTitle? = null,
    ) = CoStarGroup(
        members = members.map { it.toConnection() },
        filmsTogether = films.size,
        items = films.map { tmdbUuid(it.id).toString() },
        title = title,
    )

    /** Co-directors of exactly the same films as one entry ("Joel & Ethan Coen") */
    private fun directorGroups(directors: List<Together>): List<CoStarGroup> =
        directors.groupBy { it.filmIds }.values.map { same ->
            val title =
                if (same.size > 1) {
                    CoStarGroupTitle(kind = "directors", name = directorsName(same.map { it.person.name }))
                } else {
                    null
                }
            group(same, same.first().films, title)
        }

    /** "Joel & Ethan Coen" with a shared surname, else "Lord & Miller" */
    fun directorsName(names: List<String>): String {
        val parts = names.map { it.trim().split(' ') }
        val surname = parts.first().last()
        return if (parts.all { it.size > 1 && it.last() == surname }) {
            parts.joinToString(" & ") { it.dropLast(1).joinToString(" ") } + " " + surname
        } else {
            parts.joinToString(" & ") { it.last() }
        }
    }

    /**
     * Co-stars in exactly the same films as one entry. A co-star in all of a group's films and
     * more also joins the largest such group, and keeps their own entry
     */
    private fun coStarGroups(coStars: List<Together>): List<CoStarGroup> {
        val sets = coStars.groupBy { it.filmIds }
        val shared = sets.filterValues { it.size > 1 }
        val joins =
            coStars
                .mapNotNull { person ->
                    shared.keys
                        .filter { person.filmIds.size > it.size && person.filmIds.containsAll(it) }
                        .maxByOrNull { shared.getValue(it).size }
                        ?.let { it to person }
                }.groupBy({ it.first }, { it.second })
        val used = mutableSetOf<String>()
        return sets.map { (ids, same) ->
            val members = same + joins[ids].orEmpty()
            val films = same.first().films
            val title = if (members.size > 1) groupTitle(members, films, used) else null
            group(members, films, title)
        }
    }

    /** A film series, else the members, else the one director, else the films. No name twice */
    private fun groupTitle(
        members: List<Together>,
        films: List<TmdbFilm>,
        used: MutableSet<String>,
    ): CoStarGroupTitle {
        val series = films.map { it.collectionId }.distinct().singleOrNull()
        val seriesName = series?.let { films.first().collectionName }?.let { seriesName(it) }
        if (seriesName != null && used.add("series:$seriesName")) {
            return CoStarGroupTitle(kind = "series", name = seriesName)
        }
        if (members.size <= MAX_GROUP_MEMBERS_TITLE) {
            val surnames =
                members.map {
                    it.person.name
                        .trim()
                        .substringAfterLast(' ')
                }
            return CoStarGroupTitle(kind = "members", surnames = surnames)
        }
        val director =
            films
                .map { film -> film.directors.singleOrNull()?.name }
                .distinct()
                .singleOrNull()
        if (director != null && used.add("director:$director")) {
            return CoStarGroupTitle(kind = "director", name = director.substringAfterLast(' '))
        }
        return CoStarGroupTitle(kind = "films", titles = films.take(2).map { it.title })
    }

    /** "Example Collection" -> "Example" */
    private fun seriesName(collection: String): String =
        collection.replace(Regex("\\s*[-–:]?\\s*\\(?collection\\)?\\s*$", RegexOption.IGNORE_CASE), "").ifBlank { collection }

    /** Film series with two or more of the films, most first */
    private fun themes(films: List<TmdbFilm>): List<ConnectionTheme> =
        films
            .filter { it.collectionId != null }
            .sortedBy { it.releaseDate ?: LocalDate.MAX }
            .groupBy { it.collectionId!! }
            .filterValues { it.size >= MIN_TOGETHER }
            .map { (id, list) ->
                ConnectionTheme(
                    id = tmdbUuid(id).toString(),
                    name = list.first().collectionName.orEmpty(),
                    films = list.size,
                    items = list.map { tmdbUuid(it.id).toString() },
                )
            }.sortedByDescending { it.films }
}
