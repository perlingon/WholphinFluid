package com.github.damontecres.wholphin.services

import android.content.Context
import com.github.damontecres.wholphin.BuildConfig
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.hilt.StandardOkHttpClient
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Asks TMDB directly, for what neither Jellyfin nor the Media Insights plugin knows. Needs an API
 * key at build time (TMDB_API_KEY in local.properties, a v3 key or a v4 read access token); without
 * one it does nothing.
 *
 * This product uses the TMDB API but is not endorsed or certified by TMDB.
 */
@Singleton
class TmdbService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        // Without the Jellyfin sign-in, which must not go to TMDB
        @param:StandardOkHttpClient private val okHttpClient: OkHttpClient,
    ) {
        private val json get() = HomeSettingsService.jsonParser
        private val diskDir by lazy { File(context.cacheDir, "tmdb") }

        // TMDB id -> type, "" when TMDB has none
        private val seriesTypes = ConcurrentHashMap<String, String>()

        /**
         * TMDB's type for a series, such as "Miniseries" or "Scripted", found by the TMDB id
         * Jellyfin stores on it. Null when there is no key, no TMDB id, or TMDB doesn't say
         */
        suspend fun seriesType(series: BaseItem): String? {
            if (!ENABLED) return null
            val tmdbId =
                series.data.providerIds
                    ?.get("Tmdb")
                    ?.takeIf { it.isNotBlank() } ?: return null
            seriesTypes[tmdbId]?.let { return it.ifEmpty { null } }
            return withContext(WholphinDispatchers.IO) {
                val file = File(diskDir, "tv_${tmdbId}_type.txt")
                val stored =
                    try {
                        file.takeIf { it.exists() && System.currentTimeMillis() - it.lastModified() <= DISK_MAX_AGE_MS }?.readText()
                    } catch (ex: Exception) {
                        null
                    }
                val type =
                    stored ?: fetchSeriesType(tmdbId)?.also { found ->
                        try {
                            diskDir.mkdirs()
                            file.writeText(found)
                        } catch (ex: Exception) {
                            Timber.w(ex, "TMDB: could not store the type of %s", tmdbId)
                        }
                    }
                type?.also { seriesTypes[tmdbId] = it }?.ifEmpty { null }
            }
        }

        /** The type, "" when TMDB has none or doesn't know the id, or null when the request failed */
        private fun fetchSeriesType(tmdbId: String): String? =
            fetch("tv/$tmdbId")?.let { body ->
                if (body.isEmpty()) "" else json.decodeFromString<TmdbTv>(body).type.orEmpty()
            }

        // TMDB id and season number -> the season's episodes, with when they were fetched
        private val seasons = ConcurrentHashMap<String, Pair<Long, List<TmdbEpisode>>>()

        // TMDB id -> the next episode to air, with when it was fetched
        private val nextEpisodes = ConcurrentHashMap<String, Pair<Long, TmdbEpisode?>>()

        /**
         * A season's episodes as TMDB lists them, aired or not, each with its air date when TMDB
         * has one. Null when there is no key, no TMDB id, or the request failed. Kept a few hours
         */
        suspend fun seasonEpisodes(
            series: BaseItem,
            seasonNumber: Int,
        ): List<TmdbEpisode>? {
            if (!ENABLED) return null
            val tmdbId = series.tmdbId ?: return null
            val cacheKey = "$tmdbId/$seasonNumber"
            seasons[cacheKey]?.takeIf { System.currentTimeMillis() - it.first <= SCHEDULE_MAX_AGE_MS }?.let { return it.second }
            return withContext(WholphinDispatchers.IO) {
                fetch("tv/$tmdbId/season/$seasonNumber")
                    ?.let { body ->
                        if (body.isEmpty()) {
                            emptyList()
                        } else {
                            json.decodeFromString<TmdbSeason>(body).episodes.map { it.toEpisode(seasonNumber) }
                        }
                    }?.also { seasons[cacheKey] = System.currentTimeMillis() to it }
            }
        }

        /**
         * The series' next episode to air, from TMDB. Null when there is none known, no key, no
         * TMDB id, or the request failed. Kept a few hours
         */
        suspend fun nextEpisode(series: BaseItem): TmdbEpisode? {
            if (!ENABLED) return null
            val tmdbId = series.tmdbId ?: return null
            nextEpisodes[tmdbId]?.takeIf { System.currentTimeMillis() - it.first <= SCHEDULE_MAX_AGE_MS }?.let { return it.second }
            return withContext(WholphinDispatchers.IO) {
                val body = fetch("tv/$tmdbId") ?: return@withContext null
                val next =
                    body
                        .takeIf { it.isNotEmpty() }
                        ?.let { json.decodeFromString<TmdbTv>(it).nextEpisodeToAir }
                        ?.let { it.toEpisode(it.seasonNumber ?: return@let null) }
                nextEpisodes[tmdbId] = System.currentTimeMillis() to next
                next
            }
        }

        // "movie/123" or "tv/123" -> its backdrops' file paths, best first
        private val backdrops = ConcurrentHashMap<String, List<String>>()

        /**
         * The file paths of a movie's or series' backdrops without text on them, best rated
         * first, as TMDB lists them. Null when there is no key or the request failed
         */
        suspend fun backdropPaths(
            isSeries: Boolean,
            tmdbId: Int,
        ): List<String>? {
            if (!ENABLED) return null
            val key = (if (isSeries) "tv/" else "movie/") + tmdbId
            backdrops[key]?.let { return it }
            return withContext(WholphinDispatchers.IO) {
                fetch("$key/images?include_image_language=null")
                    ?.let { body ->
                        if (body.isEmpty()) {
                            emptyList()
                        } else {
                            json
                                .decodeFromString<TmdbImages>(body)
                                .backdrops
                                .sortedByDescending { it.voteAverage ?: 0.0 }
                                .mapNotNull { it.filePath?.takeIf { path -> path.isNotBlank() } }
                        }
                    }?.also { backdrops[key] = it }
            }
        }

        private val BaseItem.tmdbId: String?
            get() = data.providerIds?.get("Tmdb")?.takeIf { it.isNotBlank() }

        /** The answer's body, "" when TMDB doesn't know it (404), or null when the request failed */
        private fun fetch(path: String): String? {
            val key = BuildConfig.TMDB_API_KEY
            // A v4 read access token is long and goes in a header; a v3 key goes in the address
            val bearer = key.length > V3_KEY_MAX_LENGTH
            val url =
                "https://api.themoviedb.org/3/$path"
                    .toHttpUrl()
                    .newBuilder()
                    .apply {
                        if (!bearer) addQueryParameter("api_key", key)
                    }.build()
            val request =
                Request
                    .Builder()
                    .url(url)
                    .apply { if (bearer) header("Authorization", "Bearer $key") }
                    .header("Accept", "application/json")
                    .build()
            return try {
                okHttpClient.newCall(request).execute().use { res ->
                    when {
                        res.isSuccessful -> {
                            res.body.string()
                        }

                        res.code == 404 -> {
                            ""
                        }

                        else -> {
                            Timber.w("TMDB: %d for %s", res.code, path)
                            null
                        }
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "TMDB: request failed for %s", path)
                null
            }
        }

        companion object {
            /** Whether a key was given at build time */
            val ENABLED: Boolean get() = BuildConfig.TMDB_API_KEY.isNotBlank()

            // A series' type hardly ever changes
            private const val DISK_MAX_AGE_MS = 90L * 24 * 60 * 60 * 1000
            private const val V3_KEY_MAX_LENGTH = 40

            // Air dates move now and then
            private const val SCHEDULE_MAX_AGE_MS = 6L * 60 * 60 * 1000
        }
    }

@Serializable
private data class TmdbTv(
    @SerialName("type") val type: String? = null,
    @SerialName("next_episode_to_air") val nextEpisodeToAir: TmdbEpisodeJson? = null,
)

@Serializable
private data class TmdbImages(
    @SerialName("backdrops") val backdrops: List<TmdbImage> = emptyList(),
)

@Serializable
private data class TmdbImage(
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
)

@Serializable
private data class TmdbSeason(
    @SerialName("episodes") val episodes: List<TmdbEpisodeJson> = emptyList(),
)

@Serializable
private data class TmdbEpisodeJson(
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("season_number") val seasonNumber: Int? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("air_date") val airDate: String? = null,
) {
    fun toEpisode(season: Int) =
        TmdbEpisode(
            seasonNumber = season,
            episodeNumber = episodeNumber,
            name = name?.takeIf { it.isNotBlank() },
            airDate = airDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        )
}

/** An episode as TMDB lists it */
data class TmdbEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String?,
    // Null when not announced yet
    val airDate: LocalDate?,
)
