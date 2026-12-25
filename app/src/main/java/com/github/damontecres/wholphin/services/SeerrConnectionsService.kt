package com.github.damontecres.wholphin.services

import android.util.LruCache
import com.github.damontecres.wholphin.api.seerr.model.MovieDetails
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.ConnectionPerson
import com.github.damontecres.wholphin.data.model.ConnectionTheme
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.PersonConnections
import com.github.damontecres.wholphin.ui.toLocalDate
import com.github.damontecres.wholphin.util.WholphinDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.model.api.ImageType
import timber.log.Timber
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** Connections from Seerr, with the films and pictures they point to (by their [tmdbUuid]) */
data class SeerrConnections(
    val connections: PersonConnections,
    val films: Map<UUID, DiscoverItem>,
    // Collection id -> picture
    val themeImages: Map<String, String?>,
)

/**
 * A person's connections from their whole TMDB filmography, through Seerr. Seerr has no query
 * for it, so the credits of each film are fetched and counted here
 */
@Singleton
class SeerrConnectionsService
    @Inject
    constructor(
        private val seerrService: SeerrService,
    ) {
        // Per server and TMDB person, for as long as the app runs
        private val cache = LruCache<String, SeerrConnections>(CACHE_SIZE)

        /** Null without an active Seerr server or a TMDB id on the person */
        suspend fun connections(person: BaseItem): SeerrConnections? {
            if (!seerrService.active.first()) return null
            val tmdbId =
                person.data.providerIds
                    ?.get("Tmdb")
                    ?.toIntOrNull() ?: return null
            val key = "${seerrService.api.baseUrl}/$tmdbId"
            cache.get(key)?.let { return it }
            return withContext(WholphinDispatchers.IO) { fetch(person, tmdbId) }.also { cache.put(key, it) }
        }

        private suspend fun fetch(
            person: BaseItem,
            tmdbId: Int,
        ): SeerrConnections =
            coroutineScope {
                val credits = seerrService.api.personApi.personPersonIdCombinedCreditsGet(personId = tmdbId)
                val today = LocalDate.now()

                fun released(date: String?) = toLocalDate(date?.takeIf { it.isNotBlank() })?.isAfter(today) == false

                // The same titles the Discover rows would count: no self appearances, shorts or specials
                val actedIds =
                    credits.cast
                        .orEmpty()
                        .filter { it.mediaType == "movie" && it.adult != true && released(it.releaseDate) }
                        .filter { (it.voteCount ?: 0) >= PersonCreditFilter.MIN_VOTES }
                        .filterNot { PersonCreditFilter.isSelf(it.character) }
                        .sortedByDescending { it.voteCount }
                        .mapNotNull { it.id }
                        .distinct()
                        .take(MAX_ACTED)
                val directedIds =
                    credits.crew
                        .orEmpty()
                        .filter { it.mediaType == "movie" && it.job == "Director" && it.adult != true && released(it.releaseDate) }
                        .filter { (it.voteCount ?: 0) >= PersonCreditFilter.MIN_VOTES }
                        .sortedByDescending { it.voteCount }
                        .mapNotNull { it.id }
                        .distinct()
                        .take(MAX_DIRECTED)

                val limit = Semaphore(PARALLEL)
                val failed = AtomicInteger()
                val details =
                    (actedIds + directedIds)
                        .distinct()
                        .map { id ->
                            async {
                                limit.withPermit {
                                    try {
                                        seerrService.api.moviesApi.movieMovieIdGet(movieId = id)
                                    } catch (ex: CancellationException) {
                                        throw ex
                                    } catch (ex: Exception) {
                                        Timber.w(ex, "Could not get film %s", id)
                                        failed.incrementAndGet()
                                        null
                                    }
                                }
                            }
                        }.awaitAll()
                        .filterNotNull()
                        .associateBy { it.id }
                // Better the library's connections than half an answer kept for the whole session
                check(failed.get() <= details.size) { "Most film requests failed" }

                val films = details.values.mapNotNull { toFilm(it) }.associateBy { it.id }
                val built =
                    SeerrConnectionsBuilder.build(
                        self = ConnectionPerson(id = person.id.toString(), name = person.name.orEmpty()),
                        selfTmdbId = tmdbId,
                        acted = actedIds.mapNotNull { films[it] },
                        directed = directedIds.mapNotNull { films[it] },
                    )

                // Sizes and pictures only for the collections that can be shown
                val shownThemes =
                    (built.themes.take(MAX_THEMES) + built.directedThemes.orEmpty().take(MAX_THEMES))
                        .distinctBy { it.id }
                val collections =
                    shownThemes
                        .mapNotNull { theme -> theme.uuid?.tmdbId?.let { theme.id to it } }
                        .map { (themeId, collectionId) ->
                            async {
                                try {
                                    val collection =
                                        seerrService.api.collectionApi.collectionCollectionIdGet(collectionId = collectionId)
                                    val size = collection.parts.orEmpty().count { released(it.releaseDate) }
                                    val image =
                                        seerrService.createImageUrl(ImageType.BACKDROP, collection.backdropPath, null)
                                    themeId to (size to image)
                                } catch (ex: CancellationException) {
                                    throw ex
                                } catch (ex: Exception) {
                                    Timber.w(ex, "Could not get collection %s", collectionId)
                                    null
                                }
                            }
                        }.awaitAll()
                        .filterNotNull()
                        .toMap()

                fun sized(themes: List<ConnectionTheme>) =
                    themes.map { it.copy(collectionSize = maxOf(it.films, collections[it.id]?.first ?: 0)) }

                SeerrConnections(
                    connections =
                        built.copy(
                            themes = sized(built.themes),
                            directedThemes = sized(built.directedThemes.orEmpty()),
                        ),
                    films =
                        details.values
                            .filter { it.id != null }
                            .associate { tmdbUuid(it.id!!) to seerrService.createDiscoverItem(it) },
                    themeImages = collections.mapValues { it.value.second },
                )
            }

        private suspend fun toFilm(movie: MovieDetails): TmdbFilm? {
            val id = movie.id ?: return null

            suspend fun person(
                personId: Int,
                name: String,
                profilePath: String?,
            ) = TmdbPerson(personId, name, seerrService.createImageUrl(ImageType.PRIMARY, profilePath, null))

            return TmdbFilm(
                id = id,
                releaseDate = toLocalDate(movie.releaseDate?.takeIf { it.isNotBlank() }),
                title = movie.title.orEmpty(),
                directors =
                    movie.credits
                        ?.crew
                        .orEmpty()
                        .filter { it.job == "Director" && it.id != null && it.name != null }
                        .map { person(it.id!!, it.name!!, it.profilePath) },
                cast =
                    movie.credits
                        ?.cast
                        .orEmpty()
                        .filter { it.id != null && it.name != null && !PersonCreditFilter.isSelf(it.character) }
                        .take(SeerrConnectionsBuilder.CAST_LIMIT)
                        .map { person(it.id!!, it.name!!, it.profilePath) },
                collectionId = movie.collection?.id,
                collectionName = movie.collection?.name,
            )
        }

        private companion object {
            const val CACHE_SIZE = 16
            const val MAX_ACTED = 80
            const val MAX_DIRECTED = 40
            const val MAX_THEMES = 4
            const val PARALLEL = 6
        }
    }
