package com.github.damontecres.wholphin.services

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.ui.nav.BackdropDebug
import com.github.damontecres.wholphin.ui.nav.BackdropRecipe
import com.github.damontecres.wholphin.ui.nav.BackdropSize
import com.github.damontecres.wholphin.ui.nav.MaskRequest
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A finished backdrop from the Backdrops Enhanced plugin (media-backdrop-picker): the picture
 * already mirrored, moved and masked by the server, as WebP with alpha. When there is one it is
 * drawn instead of the app's own edge fades; when there is none the app fades the edges itself.
 */
data class BackdropMask(
    /** Changes whenever the server makes the picture again, so it is part of every cache key */
    val version: String,
    /** The picture was mirrored left to right before it was moved */
    val mirror: Boolean,
    /** How far the picture was moved to the left, as a share of its width, after the mirroring */
    val shift: Float,
    /** The side facing the screen edge is faded too, for wide screens with a gap there */
    val outerSideFaded: Boolean = false,
    /** The blurred background layers, bottom to top; empty when the server made none */
    val layers: List<BackdropLayer> = emptyList(),
    /** Where the finished picture lies on the layers, as shares of a layer's width and height */
    val picture: LayerRect? = null,
    /**
     * Only for a picture in the middle of the screen: how far to move it from there, as a share of
     * its own width, positive to the right. Meant for a 21:9 screen
     */
    val offset: Float = 0f,
    /** Only for a picture in the middle: the sides that are one flat colour, to be carried on to the screen's edge */
    val solidLeft: Color? = null,
    val solidRight: Color? = null,
    /**
     * An edge of the picture is one flat colour, or it stands on one (the vignettes are then
     * fainter, see forFlatEdge). Null when the server made no background, so it is not known
     */
    val flatEdge: Boolean? = null,
    private val baseUrl: HttpUrl,
) {
    /** A background layer, by its name in [layers] */
    fun layerUrl(name: String): String =
        baseUrl
            .newBuilder()
            .addPathSegment(name)
            .build()
            .toString()

    /** The finished picture at the nearest width the server has that is at least [width] pixels */
    fun imageUrl(width: Int): String =
        baseUrl
            .newBuilder()
            .addPathSegment("image")
            .setQueryParameter("width", width.coerceAtLeast(1).toString())
            .build()
            .toString()
}

/**
 * One of the server's blurred background layers: drawn once per entry in [blend], in order, with
 * that blend mode (CSS names, such as overlay or soft-light) and opacity
 */
data class BackdropLayer(
    val name: String,
    val blend: List<Pair<String, Float>>,
)

/** A rectangle as shares of a layer's width and height */
data class LayerRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

@Serializable
private data class LayerAnswer(
    val name: String,
    val blend: List<JsonArray> = emptyList(),
)

@Serializable
private data class RectAnswer(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

@Serializable
private data class BackgroundAnswer(
    val layers: List<LayerAnswer> = emptyList(),
    val picture: RectAnswer? = null,
    // The flat edges' colours, by side (left, right, bottom)
    val edges: Map<String, String> = emptyMap(),
)

@Serializable
private data class MaskList(
    val mirrored: List<String> = emptyList(),
)

/**
 * Which backdrops the server shows mirrored, by Jellyfin image tag. Cards show backdrops without
 * the mask but mirrored the same way, so a card and its page backdrop face the same direction.
 * Backed by Compose state, so cards flip as soon as the list arrives
 */
object BackdropMirrors {
    private var tags by mutableStateOf<Set<String>>(emptySet())

    // Set by BackdropMaskService: asks the server for the list again when it is due
    internal var refresh: () -> Unit = {}

    /** Whether the backdrop at [imageUrl] (a Jellyfin backdrop URL) is to be shown mirrored */
    fun isMirrored(imageUrl: String?): Boolean {
        // Also fetches the recipe, which the device bake uses with deviceBake too
        refresh()
        if (BackdropDebug.deviceBake) return false
        val tag = BackdropMaskService.parse(imageUrl)?.second ?: return false
        return tag in tags
    }

    internal fun set(mirrored: Set<String>) {
        tags = mirrored
    }

    internal fun add(
        tag: String,
        mirrored: Boolean,
    ) {
        val now = tags
        if (mirrored && tag !in now) {
            tags = now + tag
        } else if (!mirrored && tag in now) {
            tags = now - tag
        }
    }
}

/**
 * Finished pictures that could not be fetched, although the server said it has them. For a while
 * the app treats them as not made: it draws the original and bakes the background itself, the
 * same as for a picture that is not finished. Backed by Compose state, so the backdrop changes
 * over as soon as a failure is noted
 */
object BrokenBackdropMasks {
    private const val FOR_MS = 2 * 60_000L

    // Picture version -> until when it is left alone
    private var until by mutableStateOf<Map<String, Long>>(emptyMap())

    fun add(
        mask: BackdropMask,
        now: Long = System.currentTimeMillis(),
    ) {
        until = until.filterValues { it > now } + (mask.version to now + FOR_MS)
    }

    /** [mask], or null while its picture could not be fetched */
    fun usable(
        mask: BackdropMask?,
        now: Long = System.currentTimeMillis(),
    ): BackdropMask? = mask?.takeIf { (until[it.version] ?: 0L) <= now }
}

/** The ways the server can finish a backdrop, by what is asked for; null is left to the server */
@Serializable
private data class MaskAnswer(
    val version: String? = null,
    val mirror: Boolean = false,
    val shift: Float = 0f,
    // The sides that are faded; left out by servers that only know the usual left and bottom
    val fade: List<String>? = null,
    // Left out by servers that only know a picture to the right
    val placement: String? = null,
    val offset: Float = 0f,
    val solid: Map<String, String> = emptyMap(),
    val status: String? = null,
    // The server has not made the picture again since its recipe or rules changed, so the
    // background layers are old ones
    val outdated: Boolean = false,
    val background: BackgroundAnswer? = null,
)

/**
 * Looks up the finished backdrop for a Jellyfin backdrop URL, at
 * `GET /BackdropPicker/Mask/{itemId}?tag=` on the Jellyfin server. The plugin never waits for a
 * picture to be made: a missing one answers 404 (and is queued there), so asking costs one
 * quick request, and the answer is kept so each backdrop is asked about once in a while at most.
 */
@Singleton
class BackdropMaskService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
    ) {
        private val json = Json { ignoreUnknownKeys = true }

        private sealed interface Entry {
            data class Found(
                val mask: BackdropMask,
                // Asked about again after this: the server may have made it again since
                val until: Long,
            ) : Entry

            data class Missing(
                val until: Long,
            ) : Entry
        }

        // "itemId/tag" -> the answer
        private val cache = ConcurrentHashMap<String, Entry>()

        // Requests on their way, so one backdrop is asked about once at a time
        private val inFlight = ConcurrentHashMap<String, Deferred<BackdropMask?>>()

        // Lookups outlive the caller that started them, so a slow answer is still kept
        private val scope = CoroutineScope(SupervisorJob() + WholphinDispatchers.IO)

        // The recipe the server bakes backgrounds with, for the backgrounds baked here (see
        // BackdropRecipe). Asked for with the list of mirrored backdrops
        @Volatile
        private var recipeTag: String? = null

        @Volatile
        private var recipeBody: String? = null

        @Volatile
        private var recipeAskedAt = 0L

        /** Asks for the recipe again when it is due. An unchanged one costs a short answer */
        private fun checkRecipe() {
            val now = System.currentTimeMillis()
            if (now - recipeAskedAt <= RECIPE_CHECK_MS || now < noPluginUntil || api.baseUrl == null) return
            recipeAskedAt = now
            scope.launch { fetchRecipe() }
        }

        private fun fetchRecipe() {
            val base = api.baseUrl?.toHttpUrlOrNull() ?: return
            val url =
                base
                    .newBuilder()
                    .addPathSegment("BackdropPicker")
                    .addPathSegment("Recipe")
                    .build()
            try {
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .get()
                        .apply { recipeTag?.let { header("If-None-Match", it) } }
                        .build()
                okHttpClient.newCall(request).execute().use { res ->
                    if (res.code == 200) {
                        val body = res.body.string()
                        BackdropRecipe.received(context, body)
                        recipeTag = res.header("ETag")
                        // What was kept about the pictures was for the old recipe: asked about
                        // again, the server says which of them it has not made again yet
                        if (recipeBody != null && body != recipeBody) cache.clear()
                        recipeBody = body
                    }
                }
            } catch (e: Exception) {
                Timber.w("Backdrop recipe failed: %s", e.message)
            }
        }

        // Until when the server is taken to have no such plugin (its 404 carried no status)
        @Volatile
        private var noPluginUntil = 0L

        // When the list of mirrored backdrops was last asked for, see BackdropMirrors
        @Volatile
        private var listAskedAt = 0L

        init {
            BackdropMirrors.refresh = {
                checkRecipe()
                val now = System.currentTimeMillis()
                if (now - listAskedAt > LIST_REFRESH_MS && now >= noPluginUntil && api.baseUrl != null) {
                    listAskedAt = now
                    scope.launch { fetchList() }
                }
            }
        }

        private fun fetchList() {
            val base = api.baseUrl?.toHttpUrlOrNull() ?: return
            val url =
                base
                    .newBuilder()
                    .addPathSegment("BackdropPicker")
                    .addPathSegment("Masks")
                    .build()
            try {
                okHttpClient
                    .newCall(
                        Request
                            .Builder()
                            .url(url)
                            .get()
                            .build(),
                    ).execute()
                    .use { res ->
                        if (res.isSuccessful) {
                            val list = json.decodeFromString<MaskList>(res.body.string())
                            Snapshot.withMutableSnapshot { BackdropMirrors.set(list.mirrored.toSet()) }
                        } else if (res.code == 404) {
                            // No plugin (or masks off): asked again after a while
                            noPluginUntil = System.currentTimeMillis() + NO_PLUGIN_MS
                        }
                    }
            } catch (e: Exception) {
                Timber.w("Backdrop mirror list failed: %s", e.message)
                // Asked again soon rather than after the full refresh time
                listAskedAt = System.currentTimeMillis() - LIST_REFRESH_MS + RETRY_SOON_MS
            }
        }

        /**
         * The finished backdrop for [imageUrl], a Jellyfin backdrop URL, or null when there is none
         * (not made yet, not a backdrop, no plugin, or the server did not answer in time)
         */
        suspend fun forImageUrl(
            imageUrl: String?,
            size: BackdropSize = BackdropSize.current(),
        ): BackdropMask? {
            if (BackdropDebug.deviceBake) return null
            val (itemId, tag) = parse(imageUrl) ?: return null
            // Which finished picture the page's layout asks for (see BackdropLayout.maskRequests):
            // with room beside the picture that side is faded as well. Until the server has made
            // that version (or if it cannot) the usual one is used, and Backdrop fades the side itself
            // The layout's name goes with it, for that layout's own background layers
            val requests = FluidLayout.maskRequests(context, size)
            return firstOf(itemId, tag, requests)
        }

        /**
         * The backdrop at [imageUrl] finished for the screensaver, from its layout in the recipe
         * (placement center), or null when there is none (see [forImageUrl]) or the original picture
         * is to be shown (the screen is no wider than the picture)
         */
        suspend fun forMiddleOfScreen(imageUrl: String?): BackdropMask? {
            if (BackdropDebug.deviceBake) return null
            val (itemId, tag) = parse(imageUrl) ?: return null
            val requests = FluidLayout.screensaverMaskRequests(context).filter { it.isCenter }
            return firstOf(itemId, tag, requests)
        }

        private suspend fun firstOf(
            itemId: String,
            tag: String,
            requests: List<MaskRequest>,
        ): BackdropMask? {
            if (requests.isEmpty()) return null
            checkRecipe()
            return withTimeoutOrNull(TIMEOUT_MS) {
                requests.firstNotNullOfOrNull { lookUp(itemId, tag, it) }
            }
        }

        private suspend fun lookUp(
            itemId: String,
            tag: String,
            variant: MaskRequest,
        ): BackdropMask? {
            val key = "$itemId/$tag/$variant"
            val now = System.currentTimeMillis()
            when (val hit = cache[key]) {
                is Entry.Found -> {
                    // An old answer is used this once, while a new one is fetched for next time
                    if (now >= hit.until) pending(itemId, tag, variant, key).start()
                    return hit.mask
                }

                is Entry.Missing -> {
                    if (now < hit.until) return null
                }

                null -> {}
            }
            if (now < noPluginUntil) return null
            return withContext(WholphinDispatchers.IO) {
                val pending = pending(itemId, tag, variant, key)
                pending.start()
                // The callers stop waiting after a while: without an answer the edges are faded by
                // the app this time, and the answer (still on its way) is used the next time
                pending.await()
            }
        }

        // The request on its way for [key], or a new one that has yet to be started
        private fun pending(
            itemId: String,
            tag: String,
            variant: MaskRequest,
            key: String,
        ): Deferred<BackdropMask?> =
            inFlight.computeIfAbsent(key) {
                scope.async(start = CoroutineStart.LAZY) { fetch(itemId, tag, variant, key) }
            }

        // After a failed request an earlier answer is better than none
        private fun keepEarlier(key: String): BackdropMask? {
            val until = System.currentTimeMillis() + RETRY_SOON_MS
            val earlier = cache[key] as? Entry.Found
            cache[key] = earlier?.copy(until = until) ?: Entry.Missing(until)
            return earlier?.mask
        }

        private fun fetch(
            itemId: String,
            tag: String,
            variant: MaskRequest,
            key: String,
        ): BackdropMask? {
            val base = api.baseUrl?.toHttpUrlOrNull() ?: return null
            val maskUrl =
                base
                    .newBuilder()
                    .addPathSegment("BackdropPicker")
                    .addPathSegment("Mask")
                    .addPathSegment(itemId)
                    .setQueryParameter("tag", tag)
                    .apply {
                        variant.query.forEach { (name, value) -> setQueryParameter(name, value) }
                    }.build()
            return try {
                okHttpClient
                    .newCall(
                        Request
                            .Builder()
                            .url(maskUrl)
                            .get()
                            .build(),
                    ).execute()
                    .use { res ->
                        val body = res.body.string()
                        val answer = runCatching { json.decodeFromString<MaskAnswer>(body) }.getOrNull()
                        val now = System.currentTimeMillis()
                        // An older server passes over the placement and answers with the usual picture
                        val placed = !variant.isCenter || answer?.placement == variant.placement
                        val found = answer?.takeIf { res.isSuccessful && it.version != null && placed }
                        val version = found?.version
                        if (res.code >= 500 && cache[key] is Entry.Found) {
                            keepEarlier(key)
                        } else if (found != null && version != null) {
                            val mask =
                                BackdropMask(
                                    version = version,
                                    mirror = found.mirror,
                                    shift = found.shift.coerceIn(0f, 0.5f),
                                    outerSideFaded = "right" in found.fade.orEmpty(),
                                    // Old layers are left out, so the background is baked
                                    // here with the current recipe meanwhile
                                    layers =
                                        found.background
                                            ?.layers
                                            ?.takeUnless { found.outdated }
                                            .orEmpty()
                                            .filter { LAYER_NAME.matches(it.name) }
                                            .map { layer ->
                                                BackdropLayer(
                                                    name = layer.name,
                                                    blend =
                                                        layer.blend.mapNotNull { entry ->
                                                            val mode = entry.getOrNull(0)?.jsonPrimitive?.contentOrNull
                                                            val opacity = entry.getOrNull(1)?.jsonPrimitive?.floatOrNull ?: 1f
                                                            mode?.let { it to opacity.coerceIn(0f, 1f) }
                                                        },
                                                )
                                            },
                                    picture =
                                        found.background?.picture?.takeIf { !found.outdated && it.width > 0f && it.height > 0f }?.let {
                                            LayerRect(it.left, it.top, it.width, it.height)
                                        },
                                    offset = found.offset.coerceIn(-0.5f, 0.5f),
                                    solidLeft = parseColor(found.solid["left"]),
                                    solidRight = parseColor(found.solid["right"]),
                                    flatEdge =
                                        found.background?.let { background ->
                                            isFlatEdged(background.edges.keys, background.layers.map { it.name })
                                        },
                                    baseUrl =
                                        maskUrl
                                            .newBuilder()
                                            .setQueryParameter("v", version)
                                            .build(),
                                )
                            cache[key] = Entry.Found(mask, now + FOUND_MS)
                            if (found.outdated) checkRecipe()
                            // A picture in the middle is never mirrored, which says nothing about the cards
                            if (!variant.isCenter) {
                                Snapshot.withMutableSnapshot { BackdropMirrors.add(tag, mask.mirror) }
                            }
                            mask
                        } else {
                            val status = answer?.status
                            if (status == null && res.code == 404) {
                                // Jellyfin's own 404: the plugin is not installed
                                noPluginUntil = now + NO_PLUGIN_MS
                            }
                            val wait =
                                when {
                                    // Too old a server: the same answer until it is updated
                                    res.isSuccessful && !placed -> RETRY_LATER_MS

                                    // Being made now, or tried again by the server after a while
                                    status == "queued" || status == "failed" -> RETRY_SOON_MS

                                    // Will not change for this tag
                                    status in setOf("unsupported", "stale", "off", "bad-request") -> RETRY_LATER_MS

                                    else -> RETRY_SOON_MS
                                }
                            cache[key] = Entry.Missing(now + wait)
                            null
                        }
                    }
            } catch (e: Exception) {
                Timber.w("Backdrop mask lookup failed: %s", e.message)
                keepEarlier(key)
            } finally {
                inFlight.remove(key)
            }
        }

        companion object {
            private const val TIMEOUT_MS = 1_500L
            private const val FOUND_MS = 2 * 60_000L
            private const val RECIPE_CHECK_MS = 60_000L

            private const val RETRY_SOON_MS = 2 * 60_000L
            private const val RETRY_LATER_MS = 30 * 60_000L
            private const val NO_PLUGIN_MS = 30 * 60_000L
            private const val LIST_REFRESH_MS = 30 * 60_000L

            /**
             * Item id and image tag of a Jellyfin backdrop URL (`/Items/{id}/Images/Backdrop[/{n}]?tag=`),
             * or null for anything else (posters, episode pictures, chapter images, other servers)
             */
            internal fun parse(imageUrl: String?): Pair<String, String>? {
                val url = imageUrl?.toHttpUrlOrNull() ?: return null
                val segments = url.pathSegments
                val items = segments.indexOfLast { it.equals("Items", ignoreCase = true) }
                if (items < 0) return null
                val itemId = segments.getOrNull(items + 1) ?: return null
                if (!segments.getOrNull(items + 2).equals("Images", ignoreCase = true)) return null
                if (!segments.getOrNull(items + 3).equals("Backdrop", ignoreCase = true)) return null
                val tag = url.queryParameter("tag")?.takeIf { it.isNotBlank() } ?: return null
                if (!PLAIN.matches(tag) || !ID.matches(itemId)) return null
                return itemId.replace("-", "") to tag
            }

            /**
             * Whether the server found a flat edge ([edges], the sides of `background.edges`) or
             * put the picture on one colour (the layer named fill)
             */
            internal fun isFlatEdged(
                edges: Collection<String>,
                layers: List<String>,
            ): Boolean = edges.isNotEmpty() || "fill" in layers

            /** A colour written as #rrggbb, or null for anything else */
            internal fun parseColor(hex: String?): Color? =
                hex?.takeIf { HEX_COLOR.matches(it) }?.let { Color(0xFF000000 or it.drop(1).toLong(16)) }

            private val HEX_COLOR = Regex("^#[0-9a-fA-F]{6}$")
            private val LAYER_NAME = Regex("^[a-z]{1,20}$")
            private val PLAIN = Regex("^[A-Za-z0-9_-]{1,100}$")
            private val ID = Regex("^[0-9a-fA-F-]{32,36}$")
        }
    }
