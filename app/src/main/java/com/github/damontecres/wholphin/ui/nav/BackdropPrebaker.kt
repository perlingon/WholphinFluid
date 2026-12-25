package com.github.damontecres.wholphin.ui.nav

import android.content.Context
import android.util.LruCache
import com.github.damontecres.wholphin.services.MemoryTrimmer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.ImageUrlService
import com.github.damontecres.wholphin.services.VerticalCrop
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.cards.LocalEpisodeCardsShowSeason
import com.github.damontecres.wholphin.ui.cards.VerticalCropTransformation
import com.github.damontecres.wholphin.ui.components.CornerLightTransformation
import com.github.damontecres.wholphin.ui.components.LogoContrast
import com.github.damontecres.wholphin.ui.components.normalLogoUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Prepares backdrop backgrounds ahead of time, so that by the time an item gets focus its baked
 * background is usually ready and the transition is a plain crossfade between two finished images.
 *
 * Cards ask for their item's backdrop as they appear on screen ([PrebakeBackdrop]). Requests are
 * worked through one at a time in the background, most recent first (cards that appeared together
 * left to right), so what was scrolled into view last is prepared first. Pages therefore fill in from what is visible, and more is added as
 * you scroll.
 */
object BackdropPrebaker {
    // How many requests may wait at once. Older ones are dropped when more arrive, which keeps
    // the work bounded when scrolling quickly through a long page
    private const val MAX_WAITING = 40

    // Pause between two backdrops, to leave the device room for everything else
    private const val PAUSE_MS = 40L

    // Requests closer together than this count as one burst
    private const val BURST_NS = 60_000_000L
    private var lastRequestAt = 0L
    private var burstIndex = 0

    // Image addresses
    private val waiting = ArrayDeque<String>()
    private val done = LruCache<String, Boolean>(400)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var worker: Job? = null
    private var baker: (suspend (String) -> Unit)? = null

    // Card pictures whose logo corner is still to be measured (see LogoContrast), most recent first
    private val waitingCorners = ArrayDeque<CornerJob>()

    private class CornerJob(
        val context: Context,
        val url: String,
        val crop: VerticalCrop?,
    )

    // Counts finished backdrops, so waiting for one can tell when to look again
    private val finished = MutableStateFlow(0)

    /**
     * Sets what actually bakes a backdrop. The [Backdrop] on screen provides it, because the
     * recipe (theme, glows, blur layers, vignettes) lives there. Null when no backdrop is shown
     */
    fun setBaker(newBaker: (suspend (String) -> Unit)?) {
        synchronized(this) {
            baker = newBaker
        }
        if (newBaker != null) startWorker()
    }

    /**
     * Asks for the background of this backdrop image to be prepared
     */
    fun request(imageUrl: String?) {
        if (imageUrl.isNullOrBlank()) return
        synchronized(this) {
            if (done.get(imageUrl) != null) return
            // Requests that arrive together (a row of cards being composed, or requestFirst) go to
            // the front in the order they came, left to right, so the leftmost card is prepared
            // first. A request after a pause goes in front of all of them
            val now = System.nanoTime()
            if (now - lastRequestAt > BURST_NS) burstIndex = 0
            lastRequestAt = now
            waiting.removeAll { it == imageUrl }
            waiting.add(burstIndex.coerceAtMost(waiting.size), imageUrl)
            burstIndex++
            while (waiting.size > MAX_WAITING) waiting.removeLast()
        }
        startWorker()
    }

    /**
     * Asks for the corner of a card picture, where its logo sits, to be measured ahead of time
     * (how light it is, see LogoContrast.cornerLevel), so the logo is inverted from the first
     * frame. Cheap, so these go before the backdrops in the queue
     */
    fun requestCorner(
        context: Context,
        imageUrl: String?,
        crop: VerticalCrop?,
    ) {
        if (imageUrl.isNullOrBlank() || LogoContrast.hasCorner(imageUrl)) return
        synchronized(this) {
            waitingCorners.removeAll { it.url == imageUrl }
            waitingCorners.addFirst(CornerJob(context.applicationContext, imageUrl, crop))
            while (waitingCorners.size > MAX_WAITING) waitingCorners.removeLast()
        }
        startWorker()
    }

    private suspend fun measureCorner(job: CornerJob) {
        if (LogoContrast.hasCorner(job.url)) return
        val steps =
            listOfNotNull(
                job.crop?.let { VerticalCropTransformation(it) },
                CornerLightTransformation(job.url),
            )
        job.context.imageLoader.execute(
            ImageRequest
                .Builder(job.context)
                .data(job.url)
                .size(480, 270)
                .allowHardware(false)
                .transformations(steps)
                .build(),
        )
    }

    /**
     * Asks for the backdrops of the first few items to be prepared, with the first item done
     * first. For lists that are known before their cards are on screen, such as home rows that
     * load behind the loading spinner
     */
    fun requestFirst(
        items: List<BaseItem?>,
        imageUrlService: ImageUrlService,
        count: Int = 12,
    ) {
        // One burst, so the first item ends up first in the queue
        items.filterNotNull().take(count).forEach { item ->
            request(backdropImageUrl(item, imageUrlService, episodeOwnPicture = true))
        }
    }

    /**
     * Waits until this item's backdrop has been prepared, but no longer than [timeoutMs]. Returns
     * straight away when there is nothing to wait for, such as when no backdrop is set up to bake
     */
    suspend fun awaitPrepared(
        item: BaseItem?,
        imageUrlService: ImageUrlService,
        timeoutMs: Long,
    ) {
        if (item == null || synchronized(this) { baker } == null) return
        val imageUrl = backdropImageUrl(item, imageUrlService, episodeOwnPicture = true)
        if (imageUrl.isNullOrBlank()) return
        withTimeoutOrNull(timeoutMs) {
            finished.first { synchronized(this@BackdropPrebaker) { done.get(imageUrl) } != null }
        }
    }

    /**
     * Starts working through the waiting requests again after playback (see
     * [MemoryTrimmer.playbackActive], which pauses the work while a video plays)
     */
    fun resume() {
        startWorker()
    }

    private fun startWorker() {
        synchronized(this) {
            if (MemoryTrimmer.playbackActive.value) return
            if (worker?.isActive == true) return
            worker =
                scope.launch {
                    while (true) {
                        // Paused while a video plays, so it doesn't compete with the player;
                        // resume() picks up the waiting requests afterwards
                        if (MemoryTrimmer.playbackActive.value) {
                            synchronized(this@BackdropPrebaker) { worker = null }
                            return@launch
                        }
                        val corner = synchronized(this@BackdropPrebaker) { waitingCorners.removeFirstOrNull() }
                        if (corner != null) {
                            try {
                                measureCorner(corner)
                            } catch (ex: CancellationException) {
                                throw ex
                            } catch (ex: Exception) {
                                Timber.w(ex, "Could not measure card picture")
                            }
                            continue
                        }
                        val (request, bake) =
                            synchronized(this@BackdropPrebaker) {
                                val currentBaker = baker
                                if (currentBaker == null || waiting.isEmpty()) {
                                    // Re-checked inside, so a corner job added meanwhile isn't dropped
                                    if (waitingCorners.isNotEmpty()) return@synchronized null
                                    worker = null
                                    return@launch
                                }
                                waiting.removeFirst() to currentBaker
                            } ?: continue
                        try {
                            bake(request)
                            done.put(request, true)
                            finished.value++
                        } catch (ex: CancellationException) {
                            throw ex
                        } catch (ex: Exception) {
                            Timber.w(ex, "Could not prepare backdrop background")
                        }
                        delay(PAUSE_MS)
                    }
                }
        }
    }
}

/**
 * Put in a card that draws a logo over its picture, to have the picture's logo corner measured
 * ahead of time (see BackdropPrebaker.requestCorner)
 */
@Composable
fun PrebakeCardLogoCorner(
    imageUrl: String?,
    crop: VerticalCrop?,
) {
    val context = LocalContext.current
    LaunchedEffect(imageUrl) { BackdropPrebaker.requestCorner(context, imageUrl, crop) }
}

/**
 * Put in a card to have its item's backdrop background prepared ahead of time
 */
@Composable
fun PrebakeBackdrop(item: BaseItem?) {
    val imageUrlService = LocalImageUrlService.current
    val episodeOwnPicture = LocalEpisodeCardsShowSeason.current
    val context = LocalContext.current
    LaunchedEffect(item?.id) {
        if (item != null) {
            BackdropPrebaker.request(backdropImageUrl(item, imageUrlService, episodeOwnPicture))
            // The item's logo is looked at too (light or dark, grey or coloured), so it is drawn
            // with the right colours from the start
            LogoContrast.preload(context, imageUrlService.readableLogoUrl(item, normalLogoUrl(item, imageUrlService)))
        }
    }
}

// The same address the backdrop itself will use when this item gets focus
private fun backdropImageUrl(
    item: BaseItem,
    imageUrlService: ImageUrlService,
    episodeOwnPicture: Boolean,
): String? = imageUrlService.getPageBackdropUrl(item, episodeOwnPicture)

/**
 * Hands the prebaker the current recipe for baking a backdrop, and takes it away again when the
 * backdrop leaves the screen. Lives here rather than in Backdrop.kt because Live Edit cannot
 * update a file that contains an onDispose block
 */
@Composable
internal fun RegisterBackdropBaker(baker: suspend (String) -> Unit) {
    SideEffect { BackdropPrebaker.setBaker(baker) }
    DisposableEffect(Unit) {
        onDispose { BackdropPrebaker.setBaker(null) }
    }
}
