package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.util.WholphinDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.jellyfin.sdk.api.client.ApiClient
import timber.log.Timber
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Asks the Playback Helpers server plugin to read the start and end of an item's file, so a sleeping
 * disk is awake by the time playback starts. Fire and forget; without the plugin the server
 * answers 404 and nothing happens.
 */
@Singleton
class DiskWarmupService
    @Inject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + WholphinDispatchers.IO)

        // Item id -> when the server was last asked
        private val warmedAt = ConcurrentHashMap<UUID, Long>()

        fun warmUp(itemId: UUID) {
            val now = System.currentTimeMillis()
            if (now - (warmedAt[itemId] ?: 0L) < COOLDOWN_MS) return
            warmedAt[itemId] = now
            scope.launch {
                val base = api.baseUrl ?: return@launch
                val url = (base.trimEnd('/') + "/PlaybackHelpers/Warmup/$itemId").toHttpUrl()
                try {
                    okHttpClient
                        .newCall(
                            Request
                                .Builder()
                                .url(url)
                                .post(RequestBody.EMPTY)
                                .build(),
                        ).execute()
                        .close()
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Disk warm-up failed")
                }
            }
        }

        private companion object {
            // The plugin skips a file it read within 10 minutes, so ask no more often than that
            const val COOLDOWN_MS = 10L * 60 * 1000
        }
    }
