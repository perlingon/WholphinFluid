package com.github.damontecres.wholphin.services

import android.content.Context
import android.util.LruCache
import androidx.datastore.core.DataStore
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.MediaInsights
import com.github.damontecres.wholphin.data.model.PersonConnections
import com.github.damontecres.wholphin.data.model.SeriesRenewal
import com.github.damontecres.wholphin.preferences.AppPreferences
import com.github.damontecres.wholphin.preferences.MediaInsightsPreferences
import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import timber.log.Timber
import java.io.File
import java.util.Locale
import java.util.UUID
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
         * or null when there are none.
         */
        suspend fun get(itemId: UUID): MediaInsights? {
            val settings = settings()
            if (settings.disabled) return null
            return getStored(itemId)?.forDisplay(settings)
        }

        private suspend fun getStored(itemId: UUID): MediaInsights? {
            cache.get(itemId)?.let { return it.takeIf { it !== NONE && it.hasTexts } }
            val language = Locale.getDefault().language
            return withContext(WholphinDispatchers.IO) {
                readDisk(itemId, language)?.let {
                    cache.put(itemId, it)
                    return@withContext it
                }
                fetch(itemId, language)
            }?.takeIf { it !== NONE && it.hasTexts }
        }

        /**
         * Fetches the insights for the movies and series among [items] in the background, so they
         * are ready when one gets focus (the short plot in the carousels)
         */
        fun prefetch(items: List<BaseItem?>) {
            if (latestSettings.disabled) return
            val ids =
                items
                    .filter { it?.type == BaseItemKind.MOVIE || it?.type == BaseItemKind.SERIES }
                    .take(PREFETCH_PER_ROW)
                    .mapNotNull { it?.id }
                    .filter { cache.get(it) == null }
            ids.forEach { id ->
                prefetchScope.launch {
                    prefetchPermits.withPermit {
                        if (cache.get(id) == null) getStored(id)
                    }
                }
            }
        }

        private fun fetch(
            itemId: UUID,
            language: String,
        ): MediaInsights? {
            val base = api.baseUrl ?: return null
            val url =
                base.trimEnd('/') + "/MediaInsights/Items/" + itemId.toString().replace("-", "") +
                    "?language=" + language
            return try {
                okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                    when {
                        res.isSuccessful -> {
                            val text = res.body.string()
                            json.decodeFromString<MediaInsights>(text).also {
                                cache.put(itemId, it)
                                writeDisk(itemId, language, text)
                            }
                        }

                        res.code == 404 -> {
                            // No insights for this title, or no plugin on the server
                            cache.put(itemId, NONE)
                            writeDisk(itemId, language, "")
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
         * Library connections for a person page (directors, reunions, co-stars, recurring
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

        /** What is stored on disk (NONE for a title without insights), or null when missing or too old */
        private fun readDisk(
            itemId: UUID,
            language: String,
        ): MediaInsights? =
            try {
                val file = diskFile(itemId, language)
                if (!file.exists() || System.currentTimeMillis() - file.lastModified() > DISK_MAX_AGE_MS) {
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
        ) {
            try {
                diskDir.mkdirs()
                diskFile(itemId, language).writeText(text)
            } catch (ex: Exception) {
                Timber.w(ex, "Media Insights: could not store %s", itemId)
            }
        }

        /** Whether [get] would answer straight from memory, without reading the disk or asking the server */
        fun isCached(itemId: UUID): Boolean = cache.get(itemId) != null

        /** What [get] would return from memory, or null when it isn't there (see [isCached]) */
        fun peek(itemId: UUID): MediaInsights? =
            cache
                .get(itemId)
                ?.takeIf { it !== NONE && it.hasTexts && !latestSettings.disabled }
                ?.forDisplay(latestSettings)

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

            // Stored copies older than this are fetched again (the texts rarely change)
            const val DISK_MAX_AGE_MS = 3L * 24 * 60 * 60 * 1000
        }
    }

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
