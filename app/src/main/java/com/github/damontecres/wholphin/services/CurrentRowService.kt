package com.github.damontecres.wholphin.services

import android.content.Context
import androidx.annotation.StringRes
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.SlimItemFields
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetNextUpRequest
import org.jellyfin.sdk.model.api.request.GetPlaylistItemsRequest
import org.jellyfin.sdk.model.api.request.GetResumeItemsRequest
import timber.log.Timber
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * The home page's first row: a short list (at most [CurrentRow.MAX_ITEMS]) of what is most worth
 * watching right now. Candidates are scored (see [CurrentRow]) and the best kept:
 * - unfinished titles first (at most one movie and two episodes)
 * - a new episode of a series still on the air, when it is the next one to watch
 * - the next episode of a series watched lately (dated by when it was watched)
 * - the next part of a film series whose earlier part was seen lately
 * - a new series or season: its first episode, with the season's backdrop
 * - movies added lately and not seen; of a film series added together, only the first unseen part
 * - one title from the watchlist playlist, and one good unseen movie, when there is room
 */
@Singleton
class CurrentRowService
    @Inject
    constructor(
        private val api: ApiClient,
        private val franchiseService: FranchiseService,
        private val playlistCreator: PlaylistCreator,
        private val imageUrlService: ImageUrlService,
        private val tmdbService: TmdbService,
        @ApplicationContext private val context: Context,
    ) {
        suspend fun build(
            userId: UUID,
            watchlistName: String?,
            now: LocalDateTime = LocalDateTime.now(),
        ): CurrentRow.Result =
            coroutineScope {
                val resume = async { safely { resume(userId) } }
                val nextUp = async { safely { nextEpisodes(userId, now) } }
                val seasons = async { safely { newSeasons(userId, now) } }
                val movies = async { safely { newMovies(userId, now) } }
                val filmSeries = async { safely { filmSeriesNext(userId, now) } }
                val watchlist = async { safely { watchlistName?.let { watchlist(userId, it) }.orEmpty() } }
                val discover = async { safely { discover(userId, now) } }
                val candidates =
                    resume.await() + nextUp.await() + seasons.await() + movies.await() +
                        filmSeries.await() + watchlist.await() + discover.await()
                CurrentRow.choose(candidates, now).also { CurrentRowHistory.saveRow(context, it.summary, now) }
            }

        private suspend fun safely(block: suspend () -> List<CurrentRow.Candidate>): List<CurrentRow.Candidate> =
            try {
                block()
            } catch (ex: kotlinx.coroutines.CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Current row: a part failed")
                emptyList()
            }

        private suspend fun resume(userId: UUID): List<CurrentRow.Candidate> =
            api.libraryApi
                .getResumeItems(
                    GetResumeItemsRequest(
                        userId = userId,
                        fields = Fields,
                        limit = 12,
                        mediaTypes = listOf(MediaType.VIDEO),
                        enableTotalRecordCount = false,
                    ),
                ).content.items
                .mapNotNull { dto ->
                    val kind =
                        when (dto.type) {
                            BaseItemKind.MOVIE -> CurrentRow.Kind.RESUME_MOVIE
                            BaseItemKind.EPISODE -> CurrentRow.Kind.RESUME_EPISODE
                            else -> return@mapNotNull null
                        }
                    CurrentRow.Candidate(BaseItem(dto), kind, dto.userData?.lastPlayedDate)
                }

        /**
         * Next episodes (all earlier ones seen): a new one of a series still on the air, or the next
         * one of a series watched lately. The next one's date is when the series was last watched,
         * so a series watched yesterday comes before one added three days ago; a new one is dated
         * when it was added, and scores more when its series is being watched now
         */
        private suspend fun nextEpisodes(
            userId: UUID,
            now: LocalDateTime,
        ): List<CurrentRow.Candidate> =
            coroutineScope {
                val newSince = now.minusDays(CurrentRow.NEW_EPISODE_DAYS)
                val watchedSince = now.minusDays(CurrentRow.NEXT_UP_DAYS)
                // In order of when each series was last watched
                val episodes =
                    api.showApi
                        .getNextUp(
                            GetNextUpRequest(
                                userId = userId,
                                fields = Fields,
                                limit = NEXT_UP_LOOKED_AT,
                                enableResumable = false,
                                enableRewatching = false,
                                enableUserData = true,
                                enableTotalRecordCount = false,
                            ),
                        ).content.items
                if (episodes.isEmpty()) return@coroutineScope emptyList()
                val seriesIds = episodes.mapNotNull { it.seriesId }.distinct()
                val airing = async { airingSeries(userId, seriesIds) }
                val lastWatched =
                    seriesIds
                        .map { id -> async { id to lastWatched(userId, id) } }
                        .map { it.await() }
                        .toMap()
                val airingIds = airing.await()
                episodes.mapNotNull { episode ->
                    val watched = lastWatched[episode.seriesId]
                    val added = episode.dateCreated
                    when {
                        added != null &&
                            added.isAfter(newSince) &&
                            CurrentRow.airedLately(episode, now) &&
                            airingIds[episode.seriesId]?.let { seasonStillAiring(it, episode) } == true -> {
                            CurrentRow.Candidate(
                                BaseItem(episode),
                                CurrentRow.Kind.NEW_EPISODE,
                                added,
                                seriesWatched = watched,
                                finale = airingIds[episode.seriesId]?.let { isFinale(it, episode) } == true,
                            )
                        }

                        watched != null && watched.isAfter(watchedSince) -> {
                            CurrentRow.Candidate(BaseItem(episode), CurrentRow.Kind.NEXT_UP, watched)
                        }

                        else -> {
                            null
                        }
                    }
                }
            }

        /** When an episode of the series was last watched */
        private suspend fun lastWatched(
            userId: UUID,
            seriesId: UUID,
        ): LocalDateTime? =
            api.libraryApi
                .getItems(
                    GetItemsRequest(
                        userId = userId,
                        parentId = seriesId,
                        includeItemTypes = listOf(BaseItemKind.EPISODE),
                        recursive = true,
                        isPlayed = true,
                        sortBy = listOf(ItemSortBy.DATE_PLAYED),
                        sortOrder = listOf(SortOrder.DESCENDING),
                        limit = 1,
                        enableImages = false,
                        enableTotalRecordCount = false,
                    ),
                ).content.items
                .firstOrNull()
                ?.userData
                ?.lastPlayedDate

        private suspend fun airingSeries(
            userId: UUID,
            ids: List<UUID>,
        ): Map<UUID, BaseItemDto> =
            api.libraryApi
                .getItems(
                    GetItemsRequest(
                        userId = userId,
                        ids = ids,
                        fields = listOf(ItemFields.PROVIDER_IDS),
                        enableImages = false,
                        enableUserData = false,
                    ),
                ).content.items
                .filter { it.status.equals("Continuing", ignoreCase = true) }
                .associateBy { it.id }

        /**
         * Whether the episode's season still has episodes to come that haven't aired yet, or the
         * episode is the season's last (TMDB). Without TMDB (no key or no id) that can't be told, and it counts as yes
         */
        private suspend fun seasonStillAiring(
            series: BaseItemDto,
            episode: BaseItemDto,
        ): Boolean = isFinale(series, episode) || seasonHasMore(series, episode)

        /** Whether the episode is its season's last (TMDB) */
        private suspend fun isFinale(
            series: BaseItemDto,
            episode: BaseItemDto,
        ): Boolean {
            val season = episode.parentIndexNumber ?: return false
            val number = episode.indexNumber ?: return false
            val episodes = tmdbService.seasonEpisodes(BaseItem(series), season)
            return !episodes.isNullOrEmpty() && number >= episodes.maxOf { it.episodeNumber }
        }

        private suspend fun seasonHasMore(
            series: BaseItemDto,
            episode: BaseItemDto,
        ): Boolean {
            val season = episode.parentIndexNumber ?: return true
            val item = BaseItem(series)
            val episodes = tmdbService.seasonEpisodes(item, season)
            val next = tmdbService.nextEpisode(item)
            if (next != null) return next.seasonNumber == season
            episodes ?: return true
            val today = LocalDate.now()
            return episodes.any { it.airDate == null || it.airDate.isAfter(today) }
        }

        /** New series and new seasons: the season's first episode, added lately and not seen */
        private suspend fun newSeasons(
            userId: UUID,
            now: LocalDateTime,
        ): List<CurrentRow.Candidate> {
            val episodes =
                api.libraryApi
                    .getItems(
                        GetItemsRequest(
                            userId = userId,
                            includeItemTypes = listOf(BaseItemKind.EPISODE),
                            recursive = true,
                            isPlayed = false,
                            sortBy = listOf(ItemSortBy.DATE_CREATED),
                            sortOrder = listOf(SortOrder.DESCENDING),
                            fields = Fields,
                            limit = 300,
                            enableTotalRecordCount = false,
                        ),
                    ).content.items
                    // Newest first; the request can't ask for a date
                    .filter { it.dateCreated?.isAfter(now.minusDays(CurrentRow.NEW_SEASON_DAYS)) == true }
            val starts = CurrentRow.seasonStarts(episodes)
            // A series not seen at all is shown as the series itself, not an episode of it
            val seriesIds = starts.mapNotNull { it.seriesId }.distinct()
            val unseenSeries =
                if (seriesIds.isEmpty()) {
                    emptyMap()
                } else {
                    api.libraryApi
                        .getItems(GetItemsRequest(userId = userId, ids = seriesIds, fields = Fields))
                        .content.items
                        .filter { CurrentRow.isUnseen(it) }
                        .associateBy { it.id }
                }
            return starts.map { dto ->
                val series = dto.seriesId?.let { unseenSeries[it] }
                if (series != null) {
                    CurrentRow.Candidate(BaseItem(series), CurrentRow.Kind.NEW_SEASON, dto.dateCreated)
                } else {
                    val item = BaseItem(dto)
                    // The season's backdrop (or the series' backdrop for that season)
                    val backdrop = imageUrlService.getItemImageUrl(item, ImageType.BACKDROP)
                    CurrentRow.Candidate(item.copy(imageUrlOverride = backdrop), CurrentRow.Kind.NEW_SEASON, dto.dateCreated)
                }
            }
        }

        private suspend fun newMovies(
            userId: UUID,
            now: LocalDateTime,
        ): List<CurrentRow.Candidate> {
            val movies =
                api.libraryApi
                    .getItems(
                        GetItemsRequest(
                            userId = userId,
                            includeItemTypes = listOf(BaseItemKind.MOVIE),
                            recursive = true,
                            isPlayed = false,
                            sortBy = listOf(ItemSortBy.DATE_CREATED),
                            sortOrder = listOf(SortOrder.DESCENDING),
                            fields = Fields + ItemFields.PROVIDER_IDS,
                            limit = 50,
                            enableTotalRecordCount = false,
                        ),
                    ).content.items
                    .filter { CurrentRow.isNewMovie(it, now) }
            // A film series added together shows only its first unseen part
            val (together, alone) = CurrentRow.splitFilmSeries(movies)
            val firstParts =
                together.mapNotNull { group ->
                    val newest = group.maxBy { it.dateCreated ?: LocalDateTime.MIN }
                    val franchise = franchiseService.franchiseOf(BaseItem(newest))
                    val first =
                        franchise?.movies?.firstOrNull { it.data.userData?.played != true }
                            ?: BaseItem(group.minBy { it.productionYear ?: Int.MAX_VALUE })
                    CurrentRow.Candidate(first, CurrentRow.Kind.NEW_MOVIE, newest.dateCreated, wholeSeries = true)
                }
            return alone.map { CurrentRow.Candidate(BaseItem(it), CurrentRow.Kind.NEW_MOVIE, it.dateCreated) } + firstParts
        }

        /** The next unseen part of a film series whose earlier part was seen lately */
        private suspend fun filmSeriesNext(
            userId: UUID,
            now: LocalDateTime,
        ): List<CurrentRow.Candidate> {
            val since = now.minusDays(CurrentRow.FILM_SERIES_NEXT_DAYS)
            val seen =
                api.libraryApi
                    .getItems(
                        GetItemsRequest(
                            userId = userId,
                            includeItemTypes = listOf(BaseItemKind.MOVIE),
                            recursive = true,
                            isPlayed = true,
                            sortBy = listOf(ItemSortBy.DATE_PLAYED),
                            sortOrder = listOf(SortOrder.DESCENDING),
                            fields = Fields + ItemFields.PROVIDER_IDS,
                            limit = 10,
                            enableTotalRecordCount = false,
                        ),
                    ).content.items
                    .filter { it.userData?.lastPlayedDate?.isAfter(since) == true }
                    .distinctBy { it.providerIds?.get("TmdbCollection") ?: it.id.toString() }
            return seen.mapNotNull { movie ->
                val parts = franchiseService.franchiseOf(BaseItem(movie))?.movies ?: return@mapNotNull null
                val at = parts.indexOfFirst { it.id == movie.id }
                val next =
                    parts.drop(at + 1).firstOrNull { it.data.userData?.played != true }
                        ?: return@mapNotNull null
                CurrentRow.Candidate(next, CurrentRow.Kind.FILM_SERIES_NEXT, movie.userData?.lastPlayedDate)
            }
        }

        /** Unseen titles of the watchlist playlist, the oldest saved first */
        private suspend fun watchlist(
            userId: UUID,
            name: String,
        ): List<CurrentRow.Candidate> {
            val playlist =
                playlistCreator
                    .getServerPlaylists(name, null)
                    .firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return emptyList()
            return api.playlistApi
                .getPlaylistItems(GetPlaylistItemsRequest(playlistId = playlist.id, userId = userId, fields = Fields))
                .content.items
                .filter { it.userData?.played != true }
                .map { CurrentRow.Candidate(BaseItem(it), CurrentRow.Kind.WATCHLIST, null) }
        }

        /** Good unseen movies: high ratings, a hidden gem, or released around this time of year */
        private suspend fun discover(
            userId: UUID,
            now: LocalDateTime,
        ): List<CurrentRow.Candidate> =
            api.libraryApi
                .getItems(
                    GetItemsRequest(
                        userId = userId,
                        includeItemTypes = listOf(BaseItemKind.MOVIE),
                        recursive = true,
                        isPlayed = false,
                        sortBy = listOf(ItemSortBy.COMMUNITY_RATING),
                        sortOrder = listOf(SortOrder.DESCENDING),
                        fields = Fields + ItemFields.TAGS,
                        limit = 400,
                        enableTotalRecordCount = false,
                    ),
                ).content.items
                .filter { CurrentRow.isWorthDiscovering(it, now.toLocalDate()) }
                .map { CurrentRow.Candidate(BaseItem(it), CurrentRow.Kind.DISCOVER, null) }

        private companion object {
            // How many series' next episodes are looked at, the most recently watched first
            const val NEXT_UP_LOOKED_AT = 12

            val Fields = SlimItemFields + ItemFields.DATE_CREATED + ItemFields.PRIMARY_IMAGE_ASPECT_RATIO
        }
    }

/**
 * The rules of the home page's first row, apart from the server (see [CurrentRowService])
 */
object CurrentRow {
    const val MAX_ITEMS = 8

    // How long things count as new (tuning values)
    const val NEW_EPISODE_DAYS = 21L
    const val NEW_SEASON_DAYS = 21L
    const val NEW_MOVIE_DAYS = 14L

    // The next part of a film series whose earlier part was seen within this many days
    const val FILM_SERIES_NEXT_DAYS = 14L

    // The next episode of a series watched within this many days
    const val NEXT_UP_DAYS = 30L

    // A movie released this year stays a little longer
    const val NEW_MOVIE_THIS_YEAR_DAYS = 30L

    // Movies of one film series added within this many days count as added together
    const val FILM_SERIES_DAYS = 7L

    enum class Kind(
        /** Base score: higher comes first */
        val base: Double,
        /** At most this many in the row */
        val max: Int,
    ) {
        RESUME_MOVIE(1000.0, 1),
        RESUME_EPISODE(1000.0, 2),
        NEW_EPISODE(800.0, 3),
        FILM_SERIES_NEXT(700.0, 1),
        NEXT_UP(760.0, 2),
        NEW_SEASON(750.0, 2),
        NEW_MOVIE(700.0, 3),
        WATCHLIST(400.0, 1),
        DISCOVER(300.0, 1),
        ;

        /** Continues something already being watched */
        val isResume get() = this == RESUME_MOVIE || this == RESUME_EPISODE || this == NEXT_UP || this == FILM_SERIES_NEXT
        val isEpisode get() = this == NEW_EPISODE || this == NEW_SEASON
    }

    data class Candidate(
        val item: BaseItem,
        val kind: Kind,
        /** When it was played (unfinished titles) or added (new ones) */
        val date: LocalDateTime?,
        /** For a new episode: when its series was last watched */
        val seriesWatched: LocalDateTime? = null,
        /** A new episode that is its season's last */
        val finale: Boolean = false,
        /** A new movie whose film series was added together with it */
        val wholeSeries: Boolean = false,
    )

    /** What the row shows, and what its heading says */
    enum class Heading { CONTINUE, NEW_EPISODES, NEW_MOVIES, MIXED }

    data class Result(
        val items: List<BaseItem>,
        val heading: Heading,
        /** One line about how the row came out, see SUMMARY_HEADER */
        val summary: String = "",
    )

    // The tuning values in short, saved with each summary, so rows made under different rules
    // (after an app update) can be told apart
    private val RULES
        get() =
            "max$MAX_ITEMS gap${MAX_GAP.toInt()} many$MANY_NEW_MOVIES " +
                "maj${(MAJORITY * 100).toInt()} bonus${NEW_SERIES_BONUS.toInt()}"

    /** Columns of the saved summaries (time first) */
    const val SUMMARY_HEADER =
        "time;shown;heading;series;movies;series places;dropped by 70 %;left out by gap;kinds shown;rules"

    /** The score of a candidate: its kind, less a little for each day since it was played or added */
    fun score(
        candidate: Candidate,
        now: LocalDateTime,
    ): Double {
        val days = daysSince(candidate.date, now) ?: 0.0
        val age =
            when (candidate.kind) {
                // An unfinished title left alone for a long time sinks faster, so forgotten ones
                // don't take the room
                Kind.RESUME_MOVIE, Kind.RESUME_EPISODE -> {
                    minOf(days, STALE_RESUME_DAYS) * 1.0 + (days - STALE_RESUME_DAYS).coerceAtLeast(0.0) * 10.0
                }

                Kind.NEW_EPISODE, Kind.NEW_SEASON, Kind.NEXT_UP, Kind.FILM_SERIES_NEXT -> {
                    days * 5.0
                }

                Kind.NEW_MOVIE -> {
                    days * 10.0
                }

                Kind.WATCHLIST, Kind.DISCOVER -> {
                    0.0
                }
            }
        val thisYear =
            if (candidate.kind == Kind.NEW_MOVIE && candidate.item.data.productionYear == now.year) 50.0 else 0.0
        // A new episode of a series being watched now comes before one of a series left long ago
        val watching =
            if (candidate.kind == Kind.NEW_EPISODE) {
                val watched = daysSince(candidate.seriesWatched, now)
                when {
                    watched == null -> -60.0
                    watched <= 14 -> 30.0
                    watched <= 60 -> 0.0
                    else -> -60.0
                }
            } else {
                0.0
            }
        // A (season) premiere stands out among new episodes, a finale a little
        val premiere =
            when {
                candidate.kind != Kind.NEW_EPISODE -> 0.0
                candidate.item.data.indexNumber == 1 -> PREMIERE_BONUS
                candidate.finale -> FINALE_BONUS
                else -> 0.0
            }
        return candidate.kind.base - age + thisYear + watching + premiere
    }

    private fun daysSince(
        date: LocalDateTime?,
        now: LocalDateTime,
    ): Double? = date?.let { ChronoUnit.HOURS.between(it, now) / 24.0 }?.coerceAtLeast(0.0)

    // After this many days an unfinished title sinks faster (tuning value)
    const val STALE_RESUME_DAYS = 30.0

    /**
     * The row: the best candidates, each kind at most [Kind.max] times, each title and series
     * once, at most [MAX_ITEMS]. The watchlist and discover picks change once a day
     */
    fun choose(
        candidates: List<Candidate>,
        now: LocalDateTime,
    ): Result {
        val random = Random(now.toLocalDate().toEpochDay())
        val daily =
            candidates
                .filter { it.kind == Kind.WATCHLIST || it.kind == Kind.DISCOVER }
                .groupBy { it.kind }
                .mapValues { (_, list) -> list.shuffled(random) }
                .values
                .flatten()
        // The freshest new series comes before next episodes; only one of them does
        val topNewSeries =
            candidates
                .filter { it.kind == Kind.NEW_SEASON && it.item.type == BaseItemKind.SERIES }
                .maxByOrNull { score(it, now) }

        fun scoreOf(candidate: Candidate) = score(candidate, now) + if (candidate === topNewSeries) NEW_SERIES_BONUS else 0.0
        val ordered =
            (candidates.filter { it.kind != Kind.WATCHLIST && it.kind != Kind.DISCOVER } + daily)
                .sortedByDescending { scoreOf(it) }
        val chosen = mutableListOf<Candidate>()
        val ids = mutableSetOf<UUID>()
        val series = mutableSetOf<UUID>()
        val perKind = mutableMapOf<Kind, Int>()
        val perSide = mutableMapOf<Boolean, Int>()
        val skipReasons = mutableMapOf<Candidate, String>()
        // Half the row each for series and movies; with many new movies, movies get one more
        val freshMovies =
            candidates.count { it.kind == Kind.NEW_MOVIE && it.date?.isAfter(now.minusDays(FRESH_DAYS)) == true }
        val seriesPlaces = if (freshMovies >= MANY_NEW_MOVIES) MAX_ITEMS / 2 - 1 else MAX_ITEMS / 2

        // Each side only keeps what is close to its best (unfinished titles and today's pick aside),
        // so the row is shorter when one thing stands out. A sequel doesn't set the bar for new movies.
        val best =
            candidates
                .filter { it.kind !in GAP_FREE && it.kind != Kind.FILM_SERIES_NEXT }
                .groupBy { isTv(it) }
                .mapValues { (_, side) -> side.maxOf { scoreOf(it) } }

        // One reserved place, on the movie side, for either the watchlist pick or today's pick, never
        // both: they take turns day by day, and the other fills in when one has nothing
        val watchlistDay = now.toLocalDate().toEpochDay() % 2 == 0L
        val dailyKinds = if (watchlistDay) listOf(Kind.WATCHLIST, Kind.DISCOVER) else listOf(Kind.DISCOVER, Kind.WATCHLIST)
        val dailyPick = dailyKinds.firstNotNullOfOrNull { kind -> ordered.firstOrNull { it.kind == kind } }

        fun pick(
            candidate: Candidate,
            firstRound: Boolean,
        ): String? {
            val id = candidate.item.id
            val seriesId = seriesIdOf(candidate)
            val tv = isTv(candidate)
            val sideCap =
                if (!firstRound) {
                    MAX_ITEMS
                } else if (tv) {
                    seriesPlaces
                } else {
                    MAX_ITEMS - seriesPlaces
                }
            val skipped =
                when {
                    chosen.size >= MAX_ITEMS -> {
                        "row full"
                    }

                    candidate.kind in DAILY_KINDS && candidate !== dailyPick -> {
                        "not today's watchlist/discover pick"
                    }

                    id in ids -> {
                        "already in the row"
                    }

                    seriesId != null && seriesId in series -> {
                        "series already in the row"
                    }

                    (perKind[candidate.kind] ?: 0) >= candidate.kind.max -> {
                        "max ${candidate.kind.max} of this kind"
                    }

                    candidate.kind !in GAP_FREE && scoreOf(candidate) < (best[tv] ?: 0.0) - MAX_GAP -> {
                        "more than ${MAX_GAP.toInt()} below the best ${if (tv) "series" else "movie"}"
                    }

                    (perSide[tv] ?: 0) >= sideCap -> {
                        if (tv) "series' share of the row full" else "movies' share of the row full"
                    }

                    else -> {
                        null
                    }
                }
            if (skipped == null) {
                chosen.add(candidate)
                ids.add(id)
                seriesId?.let { series.add(it) }
                perKind[candidate.kind] = (perKind[candidate.kind] ?: 0) + 1
                perSide[tv] = (perSide[tv] ?: 0) + 1
            }
            return skipped
        }
        // First at most each side's share of the row; then, if one side ran short, the
        // other fills the rest
        dailyPick?.let { pick(it, firstRound = true) }
        for (candidate in ordered) {
            if (candidate === dailyPick) continue
            pick(candidate, firstRound = true)?.let { skipReasons[candidate] = it }
        }
        for (candidate in ordered) {
            if (skipReasons[candidate]?.contains("share of the row") == true) {
                // A full row keeps the first reason: it was the half-row limit that left it out
                val reason = pick(candidate, firstRound = false)
                if (reason == null) {
                    skipReasons.remove(candidate)
                } else if (reason != "row full") {
                    skipReasons[candidate] = reason
                }
            }
        }
        // Shown in score order (the second round can add lower ones after higher ones)
        chosen.sortByDescending { scoreOf(it) }
        val log =
            StringBuilder("Current row, ${candidates.size} candidates (score, kind, title, added/played: result)")
                .append(
                    "\n  $freshMovies new movies in $FRESH_DAYS days: $seriesPlaces places for series, ${MAX_ITEMS - seriesPlaces} for movies",
                )
        // The long tail of daily picks (watchlist, discover) that didn't make it is only counted
        val dailyLogged = mutableMapOf<Kind, Int>()
        var notLogged = 0
        for (candidate in ordered) {
            val skipped = skipReasons[candidate]
            if (skipped != null && candidate.kind in DAILY_KINDS) {
                val count = (dailyLogged[candidate.kind] ?: 0) + 1
                dailyLogged[candidate.kind] = count
                if (count > LOGGED_DAILY_PICKS) {
                    notLogged++
                    continue
                }
            }
            log
                .append("\n  ")
                .append("%.1f".format(java.util.Locale.ROOT, scoreOf(candidate)))
                .append(", ${candidate.kind}, ${describe(candidate.item)}, ${candidate.date?.toLocalDate() ?: "-"}")
                .append(candidate.seriesWatched?.let { " (series watched ${it.toLocalDate()})" } ?: "")
                .append(": ")
                .append(skipped ?: "SHOWN #${chosen.indexOf(candidate) + 1}")
        }
        if (notLogged > 0) log.append("\n  ($notLogged more watchlist/discover picks not listed)")
        // When one kind of row makes up most of it, the rest goes, for a clearer heading
        // (Today's pick doesn't count here or for the heading, but goes with the rest)
        val majority = majorityHeading(chosen.filter { it !== dailyPick }.map { it.kind })
        val shown =
            if (majority != null) {
                // The row's best card always stays, whatever the majority
                chosen.filter { headingOf(it.kind) == majority || it === chosen.first() }.also {
                    if (it.size < chosen.size) {
                        log.append("\n  $majority is ${(MAJORITY * 100).toInt()} % or more: ${chosen.size - it.size} others dropped")
                    }
                }
            } else {
                chosen
            }
        val heading = headingFor(shown.filter { it !== dailyPick }.map { it.kind })
        log.append("\n  heading: $heading")
        // One line each, as logcat cuts long messages
        log.lines().forEach { Timber.tag(LOG_TAG).i(it) }
        // Each card says why it is in the row, where its episode number would be
        val summary =
            listOf(
                shown.size,
                heading,
                shown.count { isTv(it) },
                shown.count { !isTv(it) },
                seriesPlaces,
                chosen.size - shown.size,
                skipReasons.values.count { it.startsWith("more than") },
                shown.joinToString(",") { it.kind.name },
                RULES,
            ).joinToString(";")
        return Result(
            shown.map {
                val note = noteFor(it, now.toLocalDate())
                val years = if (note == R.string.current_note_anniversary) anniversaryYears(it.item.data, now.toLocalDate()) else null
                it.item.copy(
                    cardNote = note,
                    cardNoteArg = years,
                    cardNoteAccent = note in NEW_NOTES,
                    cardNoteInCorner = note != null && note !in CARD_NOTES,
                    ownStillOnCard = it.kind == Kind.NEW_EPISODE || it.kind == Kind.NEXT_UP,
                )
            },
            heading,
            summary,
        )
    }

    // The share of one kind of row (see headingOf) above which the others are dropped (tuning value)
    const val MAJORITY = 0.7

    /** The heading a kind would give the row on its own; null for kinds that don't make one */
    fun headingOf(kind: Kind): Heading? =
        when {
            kind.isResume -> Heading.CONTINUE
            kind.isEpisode -> Heading.NEW_EPISODES
            kind == Kind.NEW_MOVIE -> Heading.NEW_MOVIES
            else -> null
        }

    /** The heading that makes up at least [MAJORITY] of the row, if any */
    fun majorityHeading(kinds: List<Kind>): Heading? {
        if (kinds.isEmpty()) return null
        return kinds
            .mapNotNull { headingOf(it) }
            .groupingBy { it }
            .eachCount()
            .entries
            .firstOrNull { it.value >= kinds.size * MAJORITY }
            ?.key
    }

    // Only these notes (episodes') are shown on the card; the rest go to the screen's corner
    private val CARD_NOTES =
        setOf(
            R.string.current_note_new_episode,
            R.string.current_note_premiere,
            R.string.current_note_season_premiere,
            R.string.current_note_season_finale,
            R.string.current_note_next_episode,
        )

    // Notes that say something is new
    private val NEW_NOTES =
        setOf(
            R.string.current_note_whole_series,
            R.string.current_note_new_episode,
            R.string.current_note_season_finale,
            R.string.current_note_premiere,
            R.string.current_note_season_premiere,
            R.string.current_note_new_movie,
            R.string.current_note_new_release,
            R.string.current_note_new_in_library,
            R.string.current_note_new_season,
            R.string.current_note_new_series,
        )

    // A new episode must also have aired within this many days (unknown air date counts as
    // lately); an old episode only just added to the library is a next episode instead
    const val NEW_EPISODE_AIRED_DAYS = 30L

    fun airedLately(
        episode: BaseItemDto,
        now: LocalDateTime,
    ): Boolean = episode.premiereDate?.isAfter(now.minusDays(NEW_EPISODE_AIRED_DAYS)) ?: true

    /** Released this long ago or less, a new title counts as a new release rather than just new in the library */
    const val NEW_RELEASE_DAYS = 137L

    /** Premiered in the last [NEW_RELEASE_DAYS] days (about four and a half months); unknown counts as new */
    fun isNewRelease(
        item: BaseItemDto,
        today: LocalDate,
    ): Boolean = item.premiereDate?.toLocalDate()?.isAfter(today.minusDays(NEW_RELEASE_DAYS)) ?: true

    /** Why a candidate is in the row, shown on its card */
    @StringRes
    fun noteFor(
        candidate: Candidate,
        today: LocalDate,
    ): Int? =
        when (candidate.kind) {
            // Unfinished titles need no note: the progress bar says so, and an episode keeps its
            // episode number
            Kind.RESUME_MOVIE, Kind.RESUME_EPISODE -> {
                null
            }

            Kind.NEW_EPISODE -> {
                val episode = candidate.item.data
                when {
                    candidate.finale -> R.string.current_note_season_finale
                    episode.indexNumber == 1 && episode.parentIndexNumber == 1 -> R.string.current_note_premiere
                    episode.indexNumber == 1 -> R.string.current_note_season_premiere
                    else -> R.string.current_note_new_episode
                }
            }

            // The next episode keeps its episode number
            Kind.NEXT_UP -> {
                null
            }

            Kind.NEW_SEASON -> {
                if (candidate.item.type == BaseItemKind.SERIES || (candidate.item.data.parentIndexNumber ?: 1) <= 1) {
                    // A show that premiered lately, or an older one just added
                    if (isNewRelease(candidate.item.data, today)) R.string.current_note_new_series else R.string.current_note_new_in_library
                } else {
                    R.string.current_note_new_season
                }
            }

            Kind.NEW_MOVIE -> {
                when {
                    candidate.wholeSeries -> R.string.current_note_whole_series
                    isNewRelease(candidate.item.data, today) -> R.string.current_note_new_release
                    else -> R.string.current_note_new_in_library
                }
            }

            Kind.FILM_SERIES_NEXT -> {
                R.string.current_note_sequel
            }

            Kind.WATCHLIST -> {
                R.string.current_note_watchlist
            }

            Kind.DISCOVER -> {
                when (discoverReason(candidate.item.data, today)) {
                    DiscoverReason.HIDDEN_GEM -> R.string.current_note_hidden_gem
                    DiscoverReason.ANNIVERSARY -> R.string.current_note_anniversary
                    DiscoverReason.CRITICS -> R.string.current_note_critics
                    DiscoverReason.AUDIENCE -> R.string.current_note_audience
                    null -> R.string.current_note_daily_pick
                }
            }
        }

    /** A series none of whose episodes has been watched */
    fun isUnseen(series: BaseItemDto): Boolean {
        val data = series.userData ?: return true
        return data.lastPlayedDate == null && (data.playedPercentage ?: 0.0) <= 0.0 && !data.played
    }

    private fun seriesIdOf(candidate: Candidate): UUID? =
        candidate.item.data.seriesId ?: candidate.item.id.takeIf { candidate.item.type == BaseItemKind.SERIES }

    // Series side of the row (episodes), else movie side
    private fun isTv(candidate: Candidate): Boolean =
        candidate.item.type == BaseItemKind.EPISODE || candidate.item.type == BaseItemKind.SERIES

    private val DAILY_KINDS = setOf(Kind.WATCHLIST, Kind.DISCOVER)

    // A card more than this far below the best of its side (series or movies) is left out
    // (tuning value)
    const val MAX_GAP = 80.0

    // Not held to MAX_GAP: unfinished titles, the watchlist pick and today's pick
    private val GAP_FREE = setOf(Kind.RESUME_MOVIE, Kind.RESUME_EPISODE, Kind.WATCHLIST, Kind.DISCOVER)

    // Lifts a new episode 1 (series or season premiere) above other new episodes (tuning value)
    const val PREMIERE_BONUS = 25.0

    // A season finale gets a little lift too (tuning value)
    const val FINALE_BONUS = 10.0

    // Lifts the freshest new series above next episodes (tuning value)
    private const val NEW_SERIES_BONUS = 40.0

    // At least this many new movies added within FRESH_DAYS give movies 5 of the 8 places (tuning values)
    private const val MANY_NEW_MOVIES = 6
    private const val FRESH_DAYS = 7L

    // Watchlist and discover picks listed in the log, each, when they didn't make the row
    private const val LOGGED_DAILY_PICKS = 10

    private fun describe(item: BaseItem): String =
        if (item.type == BaseItemKind.EPISODE) {
            "${item.data.seriesName} S${item.data.parentIndexNumber}E${item.data.indexNumber}"
        } else {
            // Some names already end with the year
            val year = "(${item.data.productionYear ?: "?"})"
            if (item.name?.endsWith(year) == true) item.name.orEmpty() else "${item.name} $year"
        }

    /** Logcat tag of the row's choices: adb logcat -s CurrentRow */
    const val LOG_TAG = "CurrentRow"

    fun headingFor(kinds: List<Kind>): Heading =
        when {
            kinds.isNotEmpty() && kinds.all { it.isResume } -> Heading.CONTINUE
            kinds.isNotEmpty() && kinds.all { it.isEpisode } -> Heading.NEW_EPISODES
            kinds.isNotEmpty() && kinds.all { it == Kind.NEW_MOVIE } -> Heading.NEW_MOVIES
            else -> Heading.MIXED
        }

    /** Added in the last [NEW_MOVIE_DAYS] days, or [NEW_MOVIE_THIS_YEAR_DAYS] for this year's movies */
    fun isNewMovie(
        movie: BaseItemDto,
        now: LocalDateTime,
    ): Boolean {
        val added = movie.dateCreated ?: return false
        val days = if (movie.productionYear == now.year) NEW_MOVIE_THIS_YEAR_DAYS else NEW_MOVIE_DAYS
        return added.isAfter(now.minusDays(days))
    }

    /**
     * Splits new movies into film series added together (two or more parts of one TMDb collection
     * added within [FILM_SERIES_DAYS] days of each other) and the rest
     */
    fun splitFilmSeries(movies: List<BaseItemDto>): Pair<List<List<BaseItemDto>>, List<BaseItemDto>> {
        val byCollection = movies.groupBy { it.providerIds?.get(TMDB_COLLECTION) }
        val together = mutableListOf<List<BaseItemDto>>()
        val alone = mutableListOf<BaseItemDto>()
        byCollection.forEach { (collection, group) ->
            val dates = group.mapNotNull { it.dateCreated }
            val addedTogether =
                collection != null &&
                    group.size >= 2 &&
                    dates.size == group.size &&
                    ChronoUnit.DAYS.between(dates.min(), dates.max()) <= FILM_SERIES_DAYS
            if (addedTogether) together.add(group) else alone.addAll(group)
        }
        return together to alone
    }

    /**
     * Of unseen episodes added lately, the first episode of each season that is new: its first
     * episode is among them (a new series counts as a new season 1). Only the earliest new season
     * of each series counts, so a whole series added at once is one start. Specials are left out
     */
    fun seasonStarts(episodes: List<BaseItemDto>): List<BaseItemDto> =
        episodes
            .filter { (it.parentIndexNumber ?: 0) > 0 }
            .groupBy { it.seasonId ?: it.parentId }
            .mapNotNull { (_, season) -> season.minByOrNull { it.indexNumber ?: Int.MAX_VALUE } }
            .filter { (it.indexNumber ?: Int.MAX_VALUE) <= 1 }
            .groupBy { it.seriesId ?: it.seasonId ?: it.id }
            .mapNotNull { (_, starts) -> starts.minByOrNull { it.parentIndexNumber ?: Int.MAX_VALUE } }

    /**
     * A good movie to suggest: high critic or audience ratings, a hidden gem (Media Insights'
     * "Underseen" tag), or a decent one released around this time of year
     */
    fun isWorthDiscovering(
        movie: BaseItemDto,
        today: LocalDate,
    ): Boolean = discoverReason(movie, today) != null

    /** Why a movie is worth discovering, the most telling reason first; null if it isn't */
    enum class DiscoverReason { HIDDEN_GEM, ANNIVERSARY, CRITICS, AUDIENCE }

    fun discoverReason(
        movie: BaseItemDto,
        today: LocalDate,
    ): DiscoverReason? {
        val critic = movie.criticRating ?: 0f
        val audience = movie.communityRating ?: 0f
        if (movie.tags.orEmpty().any { it.equals("Underseen", ignoreCase = true) }) return DiscoverReason.HIDDEN_GEM
        if (anniversaryYears(movie, today) != null && (critic >= 65f || audience >= 6.5f)) return DiscoverReason.ANNIVERSARY
        if (critic >= 80f) return DiscoverReason.CRITICS
        if (audience >= 7.5f) return DiscoverReason.AUDIENCE
        return null
    }

    /** How many years ago a movie premiered, when its premiere day is within two weeks of today */
    fun anniversaryYears(
        movie: BaseItemDto,
        today: LocalDate,
    ): Int? {
        val premiere = movie.premiereDate?.toLocalDate() ?: return null
        val thisYears = premiere.withYear(today.year)
        val daysApart = kotlin.math.abs(ChronoUnit.DAYS.between(thisYears, today))
        val years = today.year - premiere.year
        return years.takeIf { daysApart <= 14 && it >= 1 }
    }

    private const val TMDB_COLLECTION = "TmdbCollection"
}
