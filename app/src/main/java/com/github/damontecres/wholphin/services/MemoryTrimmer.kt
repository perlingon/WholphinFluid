package com.github.damontecres.wholphin.services

import android.content.ComponentCallbacks2
import android.content.Context
import coil3.SingletonImageLoader
import com.github.damontecres.wholphin.ui.nav.BackdropPrebaker
import com.github.damontecres.wholphin.ui.nav.bakedBackgrounds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/**
 * Keeps the app's own memory use down while a video plays and when the system runs low.
 *
 * On a TV box with little RAM, pictures kept in memory for pages that aren't on screen compete
 * with the video decoder and the player's buffer. While the player is open, background picture
 * work (backdrop baking) is paused and the in-memory picture caches are cleared; they fill up
 * again from the disk cache once the pages are shown again.
 */
object MemoryTrimmer {
    // Baked backdrop backgrounds kept in memory when the system runs low
    private const val LOW_MEMORY_BAKED_BYTES = 12 * 1024 * 1024

    private var playersOpen = 0
    private val _playbackActive = MutableStateFlow(false)

    /** True while a player page is open */
    val playbackActive: StateFlow<Boolean> = _playbackActive.asStateFlow()

    /**
     * Call when a player page opens. Pauses background picture work and clears the picture caches
     */
    fun enterPlayback(context: Context) {
        val open = synchronized(this) { ++playersOpen }
        _playbackActive.value = true
        if (open == 1) {
            // Nothing but the player is on screen: every picture in memory can be dropped. The
            // backdrop that was showing keeps its own pictures (they are still on screen behind
            // the player, just not drawn), so going back shows it at once; card pictures load
            // again from the disk cache
            Timber.i("Playback started: pausing background picture work and clearing picture memory")
            trimImageCache(context, 0.0)
            bakedBackgrounds.trimMemory(0)
        }
    }

    /** Call when a player page closes */
    fun exitPlayback() {
        val open = synchronized(this) { (playersOpen - 1).coerceAtLeast(0).also { playersOpen = it } }
        if (open == 0) {
            _playbackActive.value = false
            BackdropPrebaker.resume()
        }
    }

    /**
     * Called from [android.app.Application.onTrimMemory]. Frees picture memory that can be read
     * again from disk, more the lower the system is on memory
     */
    @Suppress("DEPRECATION")
    fun onTrimMemory(
        context: Context,
        level: Int,
    ) {
        when {
            // The app is in the background, or memory is critically low: drop everything that can
            // be reloaded
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                Timber.i("onTrimMemory(%d): clearing picture memory", level)
                trimImageCache(context, 0.0)
                bakedBackgrounds.trimMemory(0)
            }

            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                Timber.i("onTrimMemory(%d): halving picture memory", level)
                trimImageCache(context, 0.5)
                bakedBackgrounds.trimMemory(LOW_MEMORY_BAKED_BYTES)
            }

            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                trimImageCache(context, 0.75)
            }
        }
    }

    private fun trimImageCache(
        context: Context,
        share: Double,
    ) {
        try {
            val cache = SingletonImageLoader.get(context).memoryCache ?: return
            if (share <= 0.0) {
                cache.clear()
            } else {
                cache.trimToSize((cache.maxSize * share).toLong())
            }
        } catch (ex: Exception) {
            Timber.w(ex, "Could not trim the picture memory cache")
        }
    }
}
