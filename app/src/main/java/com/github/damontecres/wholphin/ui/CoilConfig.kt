package com.github.damontecres.wholphin.ui

import android.content.Context
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.CacheStrategy
import coil3.network.ConnectivityChecker
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.cachecontrol.CacheControlCacheStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.Options
import coil3.request.crossfade
import com.github.damontecres.wholphin.preferences.AppPreference
import com.github.damontecres.wholphin.preferences.AppPreferences
import com.github.damontecres.wholphin.ui.nav.BakedBackgrounds
import okhttp3.OkHttpClient
import timber.log.Timber
import kotlin.time.ExperimentalTime

/**
 * The app's image loader. [com.github.damontecres.wholphin.WholphinApplication] builds it when
 * Coil is first used, whoever that is (a screen, the screensaver, a memory trim), so nothing has
 * to set it up beforehand
 */
@OptIn(ExperimentalTime::class, ExperimentalCoilApi::class)
fun newAppImageLoader(
    context: Context,
    prefs: AppPreferences,
    okHttpClient: () -> OkHttpClient,
): ImageLoader {
    val totalDiskBytes =
        prefs.advancedPreferences.imageDiskCacheSizeBytes.let {
            if (it < AppPreference.ImageDiskCacheSize.min * AppPreference.MEGA_BIT) {
                AppPreference.ImageDiskCacheSize.defaultValue * AppPreference.MEGA_BIT
            } else {
                it
            }
        }
    // The setting is the total for images on disk: saved backdrop backgrounds get their share
    // and the image cache gets the rest
    val backdropBytes = (totalDiskBytes * BakedBackgrounds.DISK_SHARE).toLong()
    BakedBackgrounds.diskBytes = backdropBytes
    val diskCacheSizeBytes = totalDiskBytes - backdropBytes
    Timber.i("Image diskCacheSizeBytes=$diskCacheSizeBytes")
    return ImageLoader
        .Builder(context)
        .memoryCache(MemoryCache.Builder().maxSizePercent(context).build())
        .diskCache(
            DiskCache
                .Builder()
                .directory(context.cacheDir.resolve("coil3_image_cache"))
                .maxSizeBytes(diskCacheSizeBytes)
                .build(),
        ).crossfade(false)
        .components {
            add(
                OkHttpNetworkFetcherFactory(
                    cacheStrategy = { WholphinCacheStrategy(CacheControlCacheStrategy()) },
                    callFactory = { okHttpClient() },
                    // Disable connectivity checker which may be unreliable for VPNs and/or some versions of Android
                    connectivityChecker = { ConnectivityChecker { true } },
                ),
            )
        }.build()
}

/**
 * This [CacheStrategy] always prefers the cached response for Trickplay images,
 * otherwise the decision is delegated to the provided [CacheStrategy]
 *
 * The expectation is that Trickplay images will be prefetched so the cache will always be warm
 */
@OptIn(ExperimentalCoilApi::class)
private class WholphinCacheStrategy(
    private val delegate: CacheStrategy,
) : CacheStrategy {
    override suspend fun read(
        cacheResponse: NetworkResponse,
        networkRequest: NetworkRequest,
        options: Options,
    ): CacheStrategy.ReadResult =
        if (networkRequest.url.contains("/Trickplay/")) {
            CacheStrategy.ReadResult(cacheResponse)
        } else {
            delegate.read(cacheResponse, networkRequest, options)
        }

    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): CacheStrategy.WriteResult = delegate.write(cacheResponse, networkRequest, networkResponse, options)
}
