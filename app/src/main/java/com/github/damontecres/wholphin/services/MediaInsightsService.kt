package com.github.damontecres.wholphin.services

import android.util.LruCache
import com.github.damontecres.wholphin.data.model.MediaInsights
import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.util.WholphinDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import timber.log.Timber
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
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
    ) {
        private val json get() = HomeSettingsService.jsonParser

        // Item id -> insights; a title without any (or a server without the
        // plugin) is cached as NONE so the detail page doesn't ask again.
        private val cache = LruCache<UUID, MediaInsights>(200)

        /**
         * Insights for a film or series (an episode or season gives its series'),
         * or null when there are none.
         */
        @OptIn(ExperimentalSerializationApi::class)
        suspend fun get(itemId: UUID): MediaInsights? {
            cache.get(itemId)?.let { return it.takeIf { it !== NONE } }
            val base = api.baseUrl ?: return null
            val language = Locale.getDefault().language
            val url =
                base.trimEnd('/') + "/MediaInsights/Items/" + itemId.toString().replace("-", "") +
                    "?language=" + language
            return withContext(WholphinDispatchers.IO) {
                try {
                    okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                        when {
                            res.isSuccessful -> {
                                json.decodeFromStream<MediaInsights>(res.body.byteStream()).also { cache.put(itemId, it) }
                            }

                            res.code == 404 -> {
                                // No insights for this title, or no plugin on the server
                                cache.put(itemId, NONE)
                                null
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
            }?.takeIf { it.hasTexts }
        }

        /** Whether [get] would answer straight from the cache, without asking the server */
        fun isCached(itemId: UUID): Boolean = cache.get(itemId) != null

        /** What [get] would return from the cache, or null when it isn't cached (see [isCached]) */
        fun peek(itemId: UUID): MediaInsights? = cache.get(itemId)?.takeIf { it !== NONE && it.hasTexts }

        fun clear() = cache.evictAll()

        private companion object {
            val NONE = MediaInsights(skip = "none")
        }
    }
