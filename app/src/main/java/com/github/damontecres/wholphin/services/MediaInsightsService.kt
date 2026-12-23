package com.github.damontecres.wholphin.services

import android.content.Context
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.core.DataStore
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.MediaInsights
import com.github.damontecres.wholphin.data.model.PersonConnections
import com.github.damontecres.wholphin.data.model.SeriesRenewal
import com.github.damontecres.wholphin.preferences.AppPreferences
import com.github.damontecres.wholphin.preferences.MediaInsightsPreferences
import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.ui.components.startsWithEmoji
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads critics' consensus, mood, heads-up, awards and trivia from the
 * Media Insights plugin on the Jellyfin server. Returns null when the plugin
 * isn't installed or has nothing for the title, so callers just hide the block.
 */
@Singleton
class MediaInsightsService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
        private val preferences: DataStore<AppPreferences>,
    ) {
        // The user's Media Insights settings as last read, for the calls that can't wait for them
        @Volatile
        private var latestSettings: MediaInsightsPreferences = MediaInsightsPreferences.getDefaultInstance()

        private suspend fun settings(): MediaInsightsPreferences =
            preferences.data
                .first()
                .mediaInsightsPreferences
                .also { latestSettings = it }

        /** Whether the carousels may show the short plot from Media Insights */
        val carouselPlotsEnabled: Boolean
            get() = latestSettings.let { !it.disabled && !it.hideCarouselPlots }

        /** Leaves out what the user chose not to see */
        private fun MediaInsights.forDisplay(settings: MediaInsightsPreferences): MediaInsights =
            copy(
                consensus = consensus.takeUnless { settings.hideConsensus },
                consensusShort = consensusShort.takeUnless { settings.hideConsensus },
                consensusLabel = consensusLabel.takeUnless { settings.hideConsensus },
                mood = mood.takeUnless { settings.hideMood },
                headsUp = headsUp.takeUnless { settings.hideHeadsup },
                awards = awards.takeUnless { settings.hideAwards },
                trivia = if (settings.hideTrivia) emptyList() else trivia,
                renewal = renewal.takeUnless { settings.hideRenewal },
            )

        private val json get() = HomeSettingsService.jsonParser

        // Item id -> insights; a title without any (or a server without the
        // plugin) is cached as NONE so the detail page doesn't ask again.
        private val cache = LruCache<UUID, MediaInsights>(1000)

        // Item id -> when the server last confirmed what is in [cache] (or on disk). Older than
        // RECHECK_MS means it is asked again, with the stored ETag, so new or rewritten texts
        // show up while an unchanged title only costs a 304
        private val checkedAt = ConcurrentHashMap<UUID, Long>()

        // Requests on their way, so a title is asked for once at a time
        private val inFlight = ConcurrentHashMap<UUID, Deferred<MediaInsights?>>()

        // Kept on disk too, so the texts are there straight away after a restart
        private val diskDir get() = File(context.cacheDir, "media-insights")

        // Fetches ahead of time (see prefetch), a few at a time
        private val prefetchScope = CoroutineScope(SupervisorJob() + WholphinDispatchers.IO)
        private val prefetchPermits = Semaphore(3)

        init {
            prefetchScope.launch {
                preferences.data.collect { latestSettings = it.mediaInsightsPreferences }
            }
        }

        /**
         * Insights for a film or series (an episode or season gives its series'),
         * or null when there are none. [waitForCheck]: see getStored.
         */
        suspend fun get(
            itemId: UUID,
            waitForCheck: Boolean = true,
        ): MediaInsights? {
            val settings = settings()
            if (settings.disabled) return null
            return getStored(itemId, waitForCheck)?.forDisplay(settings)
        }

        /**
         * The stored copy when the server confirmed it recently; otherwise asks the server. With
         * [waitForCheck] (a detail page) the answer is awaited for a moment before falling back
         * to the stored copy; without it the stored copy is returned and checked in the background
         */
        private suspend fun getStored(
            itemId: UUID,
            waitForCheck: Boolean,
        ): MediaInsights? {
            cache.get(itemId)?.let { hit ->
                if (isFresh(itemId)) return hit.usable()
            }
            val language = Locale.getDefault().language
            return withContext(WholphinDispatchers.IO) {
                val stored =
                    cache.get(itemId) ?: readDisk(itemId, language)?.also {
                        cache.put(itemId, it)
                        checkedAt[itemId] = diskFile(itemId, language).lastModified()
                    }
                if (stored != null && isFresh(itemId)) return@withContext stored
                val request =
                    inFlight
                        .computeIfAbsent(itemId) {
                            // Started once it is in the map, so the removal below can't come first
                            prefetchScope.async(start = CoroutineStart.LAZY) {
                                try {
                                    fetch(itemId, language, stored)
                                } finally {
                                    inFlight.remove(itemId)
                                }
                            }
                        }.also { it.start() }
                when {
                    stored == null -> request.await()
                    waitForCheck -> withTimeoutOrNull(CHECK_WAIT_MS) { request.await() } ?: stored
                    else -> stored
                }
            }?.usable()
        }

        private fun isFresh(itemId: UUID) = System.currentTimeMillis() - (checkedAt[itemId] ?: 0L) <= RECHECK_MS

        private fun MediaInsights.usable() = takeIf { it !== NONE && it.hasTexts }

        /**
         * Fetches the insights for the movies and series among [items] in the background, so they
         * are ready when one gets focus (the short plot in the carousels)
         */
        fun prefetch(items: List<BaseItem?>) {
            if (latestSettings.disabled) return
            refreshCollectionNames()
            val ids =
                items
                    .filter { it?.type == BaseItemKind.MOVIE || it?.type == BaseItemKind.SERIES }
                    .take(PREFETCH_PER_ROW)
                    .mapNotNull { it?.id }
                    .filter { cache.get(it) == null }
            ids.forEach { id ->
                prefetchScope.launch {
                    prefetchPermits.withPermit {
                        if (cache.get(id) == null) getStored(id, waitForCheck = false)
                    }
                }
            }
        }

        /**
         * Asks the server, sending the ETag of [stored] so an unchanged answer is a 304. Null when
         * the request failed (the caller keeps what it has)
         */
        private fun fetch(
            itemId: UUID,
            language: String,
            stored: MediaInsights?,
        ): MediaInsights? {
            val base = api.baseUrl ?: return null
            val url =
                base.trimEnd('/') + "/MediaInsights/Items/" + itemId.toString().replace("-", "") +
                    "?language=" + language
            val etag = if (stored != null && stored !== NONE) readEtag(itemId, language) else null
            val request =
                Request
                    .Builder()
                    .url(url.toHttpUrl())
                    .apply { if (etag != null) header("If-None-Match", etag) }
                    .build()
            return try {
                okHttpClient.newCall(request).execute().use { res ->
                    when {
                        res.code == 304 && stored != null -> {
                            checkedAt[itemId] = System.currentTimeMillis()
                            diskFile(itemId, language).setLastModified(System.currentTimeMillis())
                            stored
                        }

                        res.isSuccessful -> {
                            val text = res.body.string()
                            json.decodeFromString<MediaInsights>(text).also {
                                cache.put(itemId, it)
                                checkedAt[itemId] = System.currentTimeMillis()
                                writeDisk(itemId, language, text, res.header("ETag"))
                            }
                        }

                        res.code == 404 -> {
                            // No insights for this title (yet), or no plugin on the server
                            cache.put(itemId, NONE)
                            checkedAt[itemId] = System.currentTimeMillis()
                            writeDisk(itemId, language, "", null)
                            NONE
                        }

                        else -> {
                            Timber.w("Media Insights: %d for %s", res.code, itemId)
                            null
                        }
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Media Insights: request failed for %s", itemId)
                null
            }
        }

        /**
         * TMDb's type for a series, such as "Miniseries" or "Scripted", or null when unknown. The
         * plugin knows it also for series without insights, so it has its own request when the
         * insights don't carry it. Kept on disk like the insights
         */
        suspend fun seriesType(itemId: UUID): String? {
            if (settings().disabled) return null
            cache.get(itemId)?.seriesType?.let { return it }
            seriesTypes[itemId]?.let { return it.ifEmpty { null } }
            return withContext(WholphinDispatchers.IO) {
                val file = File(diskDir, "${itemId}_type.txt")
                val stored =
                    try {
                        file.takeIf { it.exists() && System.currentTimeMillis() - it.lastModified() <= DISK_MAX_AGE_MS }?.readText()
                    } catch (ex: Exception) {
                        null
                    }
                val type =
                    stored ?: fetchSeriesType(itemId)?.also { found ->
                        try {
                            diskDir.mkdirs()
                            file.writeText(found)
                        } catch (ex: Exception) {
                            Timber.w(ex, "Media Insights: could not store the type of %s", itemId)
                        }
                    }
                type?.also { seriesTypes[itemId] = it }?.ifEmpty { null }
            }
        }

        private val seriesTypes = java.util.concurrent.ConcurrentHashMap<UUID, String>()

        /**
         * What is known about a series' next season, or null when there is nothing to show. From
         * the insights when they carry it, otherwise asked for on its own
         */
        suspend fun renewal(itemId: UUID): SeriesRenewal? {
            settings().let { if (it.disabled || it.hideRenewal) return null }
            cache.get(itemId)?.takeIf { it !== NONE }?.let { return it.renewal?.takeIf { r -> r.line != null } }
            val base = api.baseUrl ?: return null
            val language = Locale.getDefault().language
            val url =
                base.trimEnd('/') + "/MediaInsights/Items/" + itemId.toString().replace("-", "") +
                    "/Renewal?language=" + language
            return withContext(WholphinDispatchers.IO) {
                try {
                    okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                        if (res.code == 200) {
                            json.decodeFromString<SeriesRenewal>(res.body.string()).takeIf { it.line != null }
                        } else {
                            null
                        }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Media Insights: renewal request failed for %s", itemId)
                    null
                }
            }
        }

        // Person id -> library connections, for going back and forth between person pages
        private val connectionsCache = LruCache<UUID, PersonConnections>(50)

        /**
         * Library connections for a person page (directors, co-stars, recurring
         * collections), or null when the plugin isn't there, has them turned off, or the user hid them
         */
        suspend fun personConnections(personId: UUID): PersonConnections? {
            settings().let { if (it.disabled || it.hideConnections) return null }
            connectionsCache.get(personId)?.let { return it.takeUnless { c -> c.isEmpty } }
            val base = api.baseUrl ?: return null
            val url =
                base.trimEnd('/') + "/MediaInsights/Persons/" + personId.toString().replace("-", "") + "/Connections"
            return withContext(WholphinDispatchers.IO) {
                try {
                    okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                        when {
                            res.code == 200 -> {
                                json.decodeFromString<PersonConnections>(res.body.string()).also {
                                    connectionsCache.put(personId, it)
                                }
                            }

                            // Unknown person, connections turned off, or no plugin (or an older one)
                            res.code == 404 -> {
                                PersonConnections().also { connectionsCache.put(personId, it) }
                            }

                            else -> {
                                Timber.w("Media Insights: %d for the connections of %s", res.code, personId)
                                null
                            }
                        }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Media Insights: connections request failed for %s", personId)
                    null
                }
            }?.takeUnless { it.isEmpty }
        }

        /**
         * The people credited in two or more of the library's titles (any role) whose names match,
         * best match first, from the plugin's person search. Null when the plugin isn't there (or is
         * an older one), has library connections turned off, or the request failed
         */
        suspend fun searchPeople(
            query: String,
            limit: Int = 50,
        ): List<UUID>? = searchPeopleFound(query, limit)?.mapNotNull { it.id.toUUIDOrNull() }

        /**
         * Names of the people credited in two or more titles whose names match [query], best match
         * first, then most titles (one letter: names starting with it, most titles first). Null
         * as for [searchPeople]
         */
        suspend fun searchPeopleNames(
            query: String,
            limit: Int,
        ): List<String>? = searchPeopleFound(query, limit)?.mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } }

        private suspend fun searchPeopleFound(
            query: String,
            limit: Int,
        ): List<FoundPersonAnswer>? {
            if (settings().disabled) return null
            val base = api.baseUrl ?: return null
            val url =
                (base.trimEnd('/') + "/MediaInsights/Persons/Search")
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("query", query)
                    .addQueryParameter("limit", limit.toString())
                    .build()
            return withContext(WholphinDispatchers.IO) {
                try {
                    okHttpClient.newCall(Request(url)).execute().use { res ->
                        if (res.code == 200) {
                            json
                                .decodeFromString<PersonSearchAnswer>(res.body.string())
                                .people
                        } else {
                            null
                        }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Media Insights: person search failed")
                    null
                }
            }
        }

        // Recent label searches by query and language, shared by the rows of one search (each row
        // asks for the same one) and by searches typed again; kept for LABEL_SEARCH_KEEP_MS
        private val labelSearches = LinkedHashMap<String, Pair<Long, Deferred<LabelSearch?>>>()

        /**
         * The library genres and tags whose name or translation into the app's language holds
         * [query] as whole words, plus each word's matches for a search of several words. Null
         * when the plugin isn't there, has this turned off or fails. Asked once for each query for a while; a failed answer isn't kept
         */
        suspend fun searchLabels(query: String): LabelSearch? {
            val key = Locale.getDefault().language + "|" + query.trim().lowercase()
            val now = System.currentTimeMillis()
            val deferred =
                synchronized(labelSearches) {
                    labelSearches[key]
                        ?.takeIf { (at, _) -> now - at < LABEL_SEARCH_KEEP_MS }
                        ?.second
                        ?: prefetchScope.async { fetchLabels(query) }.also {
                            labelSearches[key] = now to it
                            while (labelSearches.size > LABEL_SEARCH_CACHE_SIZE) labelSearches.remove(labelSearches.keys.first())
                        }
                }
            val answer = deferred.await()
            if (answer == null) synchronized(labelSearches) { if (labelSearches[key]?.second === deferred) labelSearches.remove(key) }
            return answer
        }

        private suspend fun fetchLabels(query: String): LabelSearch? {
            if (settings().disabled) return null
            val base = api.baseUrl ?: return null
            val url =
                (base.trimEnd('/') + "/MediaInsights/Labels/Search")
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("query", query)
                    .addQueryParameter("language", Locale.getDefault().language)
                    .build()
            return withContext(WholphinDispatchers.IO) {
                try {
                    okHttpClient.newCall(Request(url)).execute().use { res ->
                        if (res.code == 200) {
                            json.decodeFromString<LabelSearch>(res.body.string())
                        } else {
                            null
                        }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Media Insights: genre and tag search failed")
                    null
                }
            }
        }

        // When the collection names were last asked for
        @Volatile
        private var collectionNamesAt = 0L

        // Item id -> when the server was last asked to wake its disks for it
        private val warmedAt = ConcurrentHashMap<UUID, Long>()

        /**
         * Asks the plugin to read the start and end of the item's file, so a sleeping disk on the
         * server is awake by the time playback starts. Fire and forget; does nothing without the
         * plugin (the plugin answers 404 and it is not tried again for a while)
         */
        fun warmUp(itemId: UUID) {
            val now = System.currentTimeMillis()
            if (now - (warmedAt[itemId] ?: 0L) < WARMUP_COOLDOWN_MS) return
            warmedAt[itemId] = now
            prefetchScope.launch {
                if (settings().disabled) return@launch
                val base = api.baseUrl ?: return@launch
                val url = (base.trimEnd('/') + "/MediaInsights/Warmup/$itemId").toHttpUrl()
                try {
                    okHttpClient
                        .newCall(
                            Request
                                .Builder()
                                .url(url)
                                .post(okhttp3.RequestBody.EMPTY)
                                .build(),
                        ).execute()
                        .close()
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Media Insights: warm-up failed")
                }
            }
        }

        /**
         * Asks the plugin for the collection names in the app's language, in the background, when
         * they were last asked for more than [RECHECK_MS] ago; [CollectionNames] then shows them
         */
        fun refreshCollectionNames() {
            val now = System.currentTimeMillis()
            if (now - collectionNamesAt < RECHECK_MS) return
            collectionNamesAt = now
            prefetchScope.launch {
                if (settings().disabled) return@launch
                val base = api.baseUrl ?: return@launch
                val language = Locale.getDefault().language
                val url =
                    (base.trimEnd('/') + "/MediaInsights/Labels/Collections")
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("language", language)
                        .build()
                try {
                    okHttpClient.newCall(Request(url)).execute().use { res ->
                        if (res.code == 200) {
                            CollectionNames.set(json.decodeFromString<CollectionNamesAnswer>(res.body.string()).names)
                        }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Media Insights: collection names failed")
                    collectionNamesAt = 0L
                }
            }
        }

        /**
         * Genres, tags (in the app's language) and people credited in two or more titles with a
         * word starting with [prefix], best first. Null when the plugin isn't there or fails.
         * [appLanguageOnly]: only genres and tags whose text is in the app's language (the plugin
         * otherwise falls back to the library's name or English words); plugins before 1.26.3
         * don't say, and all their suggestions are kept
         */
        suspend fun suggest(
            prefix: String,
            limit: Int = 5,
            appLanguageOnly: Boolean = false,
        ): List<String>? {
            val appLanguage = Locale.getDefault().language
            if (settings().disabled) return null
            val base = api.baseUrl ?: return null
            val url =
                (base.trimEnd('/') + "/MediaInsights/Suggest")
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("prefix", prefix)
                    .addQueryParameter("language", Locale.getDefault().language)
                    .addQueryParameter("limit", limit.toString())
                    .build()
            return withContext(WholphinDispatchers.IO) {
                try {
                    okHttpClient.newCall(Request(url)).execute().use { res ->
                        if (res.code == 200) {
                            json
                                .decodeFromString<SuggestAnswer>(res.body.string())
                                .suggestions
                                .filter { s ->
                                    !appLanguageOnly ||
                                        s.language == null ||
                                        s.language == appLanguage ||
                                        // The library's own names are mostly English
                                        (s.language.isEmpty() && appLanguage == "en")
                                }.map { it.text }
                                .filter { it.isNotBlank() }
                        } else {
                            null
                        }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Media Insights: suggestions failed")
                    null
                }
            }
        }

        /** The type, "" when the plugin doesn't know it, or null when the request failed */
        private fun fetchSeriesType(itemId: UUID): String? {
            val base = api.baseUrl ?: return null
            val url =
                base.trimEnd('/') + "/MediaInsights/Items/" + itemId.toString().replace("-", "") + "/SeriesType"
            return try {
                okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                    when {
                        res.code == 200 -> {
                            json.decodeFromString<SeriesTypeAnswer>(res.body.string()).seriesType.orEmpty()
                        }

                        // Unknown, not a series, or no plugin (or an older one) on the server
                        res.code == 204 || res.code == 404 -> {
                            ""
                        }

                        else -> {
                            null
                        }
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Media Insights: series type request failed for %s", itemId)
                null
            }
        }

        private fun diskFile(
            itemId: UUID,
            language: String,
        ) = File(diskDir, "${itemId}_$language.json")

        private fun etagFile(
            itemId: UUID,
            language: String,
        ) = File(diskDir, "${itemId}_$language.etag")

        private fun readEtag(
            itemId: UUID,
            language: String,
        ): String? =
            try {
                etagFile(itemId, language).takeIf { it.exists() }?.readText()?.ifBlank { null }
            } catch (ex: Exception) {
                null
            }

        /**
         * What is stored on disk (NONE for a title without insights), or null when missing. An old
         * copy is still shown at once; getStored checks it with the server
         */
        private fun readDisk(
            itemId: UUID,
            language: String,
        ): MediaInsights? =
            try {
                val file = diskFile(itemId, language)
                if (!file.exists()) {
                    null
                } else {
                    val text = file.readText()
                    if (text.isEmpty()) NONE else json.decodeFromString<MediaInsights>(text)
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Media Insights: could not read the stored copy for %s", itemId)
                null
            }

        private fun writeDisk(
            itemId: UUID,
            language: String,
            text: String,
            etag: String?,
        ) {
            try {
                diskDir.mkdirs()
                diskFile(itemId, language).writeText(text)
                // An ETag only from a plugin that sends one (1.22.3.0 and later)
                if (etag != null) etagFile(itemId, language).writeText(etag) else etagFile(itemId, language).delete()
            } catch (ex: Exception) {
                Timber.w(ex, "Media Insights: could not store %s", itemId)
            }
        }

        /** Whether [get] would answer straight from memory, without reading the disk or asking the server */
        fun isCached(itemId: UUID): Boolean = cache.get(itemId) != null

        /** What [get] would return from memory, or null when it isn't there (see [isCached]) */
        fun peek(itemId: UUID): MediaInsights? {
            // Due a check: the copy in memory now, a new one (if any) next time
            if (cache.get(itemId) != null && !isFresh(itemId)) {
                prefetchScope.launch { getStored(itemId, waitForCheck = false) }
            }
            return cache
                .get(itemId)
                ?.takeIf { it !== NONE && it.hasTexts && !latestSettings.disabled }
                ?.forDisplay(latestSettings)
        }

        /**
         * Whether the plugin is installed on the server, and its version. Reading the server's
         * plugin list needs an administrator account
         */
        suspend fun pluginStatus(): PluginStatus {
            val base = api.baseUrl ?: return PluginStatus.Unknown
            return withContext(WholphinDispatchers.IO) {
                try {
                    okHttpClient.newCall(Request((base.trimEnd('/') + "/Plugins").toHttpUrl())).execute().use { res ->
                        if (!res.isSuccessful) {
                            PluginStatus.Unknown
                        } else {
                            json
                                .decodeFromString<List<ServerPlugin>>(res.body.string())
                                .firstOrNull { it.name.equals("Media Insights", ignoreCase = true) }
                                ?.let { PluginStatus.Found(it.version, it.status) }
                                ?: PluginStatus.NotFound
                        }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Media Insights: could not read the server's plugins")
                    PluginStatus.Unknown
                }
            }
        }

        fun clear() {
            cache.evictAll()
            checkedAt.clear()
            connectionsCache.evictAll()
            try {
                diskDir.deleteRecursively()
            } catch (ex: Exception) {
                Timber.w(ex, "Media Insights: could not clear the stored copies")
            }
        }

        private companion object {
            val NONE = MediaInsights(skip = "none")

            // How many titles per home row are fetched ahead of time
            const val PREFETCH_PER_ROW = 20

            // A stored copy is checked with the server when it was last confirmed longer ago than this
            const val RECHECK_MS = 10L * 60 * 1000

            // The server skips a file read again within 10 minutes, so ask no more often than that
            const val WARMUP_COOLDOWN_MS = 10L * 60 * 1000

            // How long a detail page waits for that check before showing the stored copy
            const val CHECK_WAIT_MS = 1_500L

            // Stored series types older than this are fetched again (they rarely change)
            const val DISK_MAX_AGE_MS = 3L * 24 * 60 * 60 * 1000
        }
    }

@kotlinx.serialization.Serializable
private data class PersonSearchAnswer(
    val people: List<FoundPersonAnswer> = emptyList(),
)

/** Genres, tags and collections (library names) a search found, see [MediaInsightsService.searchLabels] */
@kotlinx.serialization.Serializable
data class LabelSearch(
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val collections: List<String> = emptyList(),
    val words: List<LabelWord> = emptyList(),
)

/** One word's genres, tags and collections in a search of several words */
@kotlinx.serialization.Serializable
data class LabelWord(
    val word: String = "",
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val collections: List<String> = emptyList(),
)

@kotlinx.serialization.Serializable
private data class CollectionNamesAnswer(
    val names: Map<String, String> = emptyMap(),
)

/** The name to show for this item: a collection's in the app's language (see [CollectionNames]) */
val org.jellyfin.sdk.model.api.BaseItemDto.shownName: String?
    get() = if (type == BaseItemKind.BOX_SET) CollectionNames.shown(name) else name

/**
 * The library's collection names in the app's language, from the Media Insights plugin (library
 * name → name to show). Empty until asked for, or without the plugin: the library's names show
 */
object CollectionNames {
    // Snapshot state, so every name on screen read through [shown] updates once the names arrive
    private var names: Map<String, String> by mutableStateOf(emptyMap())

    fun set(map: Map<String, String>) {
        val lower = map.mapKeys { it.key.lowercase() }
        if (lower != names) names = lower
    }

    /** The library names (lower case) of the collections whose name to show matches [regex] */
    fun libraryNamesShowing(regex: Regex): List<String> = names.filterValues { regex.containsMatchIn(it) }.keys.toList()

    /** Every collection's name to show (see [shown]), library names included */
    fun allShown(): List<String> = names.values.toList() + names.keys

    /** The collections' names in the app's language (Media Insights' translations) */
    fun translated(): List<String> = names.values.toList()

    /**
     * The name to show for a collection named [name] in the library. A leading emoji of the
     * library's name stays in front ("⏳ Eras"), as the Collections pages order and size by it
     */
    fun shown(name: String?): String? {
        if (name == null) return null
        // A name with an abbreviation ("BOATS (based on a true story)") stays as it is
        if (Abbreviation.containsMatchIn(name)) return name
        val translated = names[name.lowercase()]?.trim()?.takeIf { it.isNotEmpty() } ?: return name
        val prefix = emojiPrefix(name)
        return if (prefix.isEmpty() ||
            translated.startsWith(prefix.trim())
        ) {
            translated
        } else {
            prefix + translated.removePrefix(emojiPrefix(translated))
        }
    }

    // A word of three or more capital letters; "TV" in "TV · Sitcoms" is left to translate
    private val Abbreviation = Regex("(?<![\\p{L}\\p{N}])\\p{Lu}{3,}(?![\\p{L}\\p{N}])")

    /** The leading emoji of a name with the space after it, or "" */
    private fun emojiPrefix(name: String): String {
        var end = 0
        while (end < name.length) {
            val rest = name.substring(end)
            end +=
                when {
                    rest.startsWithEmoji() -> Character.charCount(rest.codePointAt(0))
                    rest[0] == '\uFE0F' || rest[0] == '\u200D' || rest[0] == ' ' -> 1
                    else -> break
                }
        }
        return name.substring(0, end)
    }
}

@kotlinx.serialization.Serializable
private data class SuggestAnswer(
    val suggestions: List<SuggestionAnswer> = emptyList(),
)

@kotlinx.serialization.Serializable
private data class SuggestionAnswer(
    val text: String = "",
    // The text's language (Media Insights 1.26.3+): a code, "" for the library's own name
    val language: String? = null,
)

@kotlinx.serialization.Serializable
private data class FoundPersonAnswer(
    val id: String,
    val name: String? = null,
)

@kotlinx.serialization.Serializable
private data class SeriesTypeAnswer(
    @kotlinx.serialization.SerialName("seriesType") val seriesType: String? = null,
)

sealed interface PluginStatus {
    data class Found(
        val version: String?,
        // Jellyfin's state for it, such as "Active"
        val state: String?,
    ) : PluginStatus

    data object NotFound : PluginStatus

    // The plugin list could not be read, usually because the user is not an administrator
    data object Unknown : PluginStatus
}

@kotlinx.serialization.Serializable
private data class ServerPlugin(
    @kotlinx.serialization.SerialName("Name") val name: String? = null,
    @kotlinx.serialization.SerialName("Version") val version: String? = null,
    @kotlinx.serialization.SerialName("Status") val status: String? = null,
)

private const val LABEL_SEARCH_KEEP_MS = 10 * 60 * 1000L
private const val LABEL_SEARCH_CACHE_SIZE = 50
