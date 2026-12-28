package com.github.damontecres.wholphin.ui.nav

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.platform.LocalContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber
import java.io.File

/**
 * The recipe for the baked background: the one the server bakes its layers with
 * (backdrop_mask/background.json in media-image-matcher), fetched through the Backdrops Enhanced
 * plugin (GET /BackdropPicker/Recipe, see BackdropMaskService) and kept on disk, so a background
 * baked on the device looks like the server's. Without the plugin the copy in
 * assets/backdrop/background.json is used. The values in Backdrop.kt are only used when neither
 * can be read.
 *
 * How the recipe's layers map onto the device bake: the layer with a `fade` is the group (its
 * tiles blurred together, faded by the ellipse and blended with the layer's blend modes); every
 * other layer's tiles are drawn on top, each with the layer's blend modes times its own opacity
 * (exact when the tile itself is drawn normally, as in today's recipe).
 *
 * The recipe places its tiles from the sharp image: x and y from its top left corner, or for a tile
 * that reflects a side, distance (from that side, outwards) and offset (along it, 0 = middle to
 * middle), all measured in the image's own width and height. Older recipes have left and top on a
 * 16:9 screen instead; both are read, and both end up as left and top on that screen, which the
 * bake then lays out so that its picture is where the image is (see [recipeScreen]).
 */
internal data class BackdropRecipe(
    val version: Int,
    val width: Int,
    val smooth: Float,
    // Where the sharp image lies on the 16:9 screen the tiles below are measured on
    val picture: RecipePicture,
    val tiles: List<Tile>,
    val groupLayers: List<Pair<BlendMode, Float>>,
    val groupFade: GroupFade?,
    // As a share of the image's width
    val flatEdgeStrip: Float,
    val flatEdgeTolerance: Float,
    val flatEdgeDarkLevel: Float,
    val flatEdgeDarkTolerance: Float,
    val edgeTint: Float?,
    val edgeTintSolid: Float?,
    val edgeTintReach: Float?,
    // Where the sharp image lies on each kind of page (client.layouts), see BackdropLayout
    val layouts: BackdropLayouts = BackdropLayouts.DEFAULT,
    // client.layouts as written, so pages and fields it leaves out can be filled in from the
    // bundled recipe (see over)
    val layoutsJson: JsonObject? = null,
    // Layouts with mirror tiles of their own (`backgrounds` in the recipe), by their names in
    // client.layouts: the whole recipe with that layout's fields laid over it
    val backgrounds: Map<String, BackdropRecipe> = emptyMap(),
    // client.vignettes, null in a recipe from before there were lists of them
    val vignettes: BackdropVignettes? = null,
) {
    /**
     * The recipe for the background of the layout named [layout] (see BackdropLayouts.nameOf): with
     * its own width, picture, smooth and layers when the recipe has them for it, else this one.
     * What is not about the tiles (the layouts, the edge tint, the vignettes) always comes from this recipe
     */
    fun forLayout(layout: String?): BackdropRecipe {
        val own = layout?.let { backgrounds[it] } ?: return this
        return own.copy(
            edgeTint = edgeTint,
            edgeTintSolid = edgeTintSolid,
            edgeTintReach = edgeTintReach,
            layouts = layouts,
            layoutsJson = layoutsJson,
            backgrounds = emptyMap(),
            vignettes = vignettes,
        )
    }

    data class GroupFade(
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float,
        val stops: List<Pair<Float, Float>>,
    )

    /**
     * This recipe with what it leaves out taken from [base], the copy bundled with the app. So a
     * server with an older recipe (or a fork without a server at all) still gets every value the
     * bundled recipe has, and the values in the code only when neither has them
     */
    fun over(base: BackdropRecipe?): BackdropRecipe =
        if (base == null) {
            this
        } else {
            copy(
                edgeTint = edgeTint ?: base.edgeTint,
                edgeTintSolid = edgeTintSolid ?: base.edgeTintSolid,
                edgeTintReach = edgeTintReach ?: base.edgeTintReach,
                layouts = BackdropLayouts.parse(layoutsJson, base.layouts),
                // The server's lists as a whole, so a layout it gives no list has the general one
                vignettes = vignettes ?: base.vignettes,
            )
        }

    companion object {
        private const val ASSET = "backdrop/background.json"

        private const val SAVED = "backdrop-recipe.json"

        // The server's recipe, once fetched (or read back from disk). Compose state, so the
        // backdrop picks up a new recipe as soon as it arrives
        private var fromServer by mutableStateOf<BackdropRecipe?>(null)

        @Volatile
        private var savedRead = false

        @Volatile
        private var bundled: BackdropRecipe? = null

        @Volatile
        private var bundledFailed = false

        // The server's recipe filled in from the bundled one, for the server recipe it was made from
        @Volatile
        private var merged: Pair<BackdropRecipe, BackdropRecipe>? = null

        fun get(context: Context): BackdropRecipe? {
            if (!savedRead) {
                savedRead = true
                try {
                    val file = File(context.filesDir, SAVED)
                    if (file.exists()) fromServer = parse(file.readText())
                } catch (e: Exception) {
                    Timber.w(e, "Could not read the saved backdrop recipe")
                }
            }
            val base = bundledRecipe(context)
            val server = fromServer ?: return base
            merged?.let { (from, result) -> if (from === server) return result }
            return server.over(base).also { merged = server to it }
        }

        // The copy in assets: the fallback for everything the server's recipe leaves out, and
        // the whole recipe without a server
        private fun bundledRecipe(context: Context): BackdropRecipe? {
            bundled?.let { return it }
            if (bundledFailed) return null
            return try {
                val text =
                    context.assets
                        .open(ASSET)
                        .bufferedReader()
                        .use { it.readText() }
                parse(text).also { bundled = it }
            } catch (e: Exception) {
                Timber.w(e, "Could not read the backdrop recipe, using the values in Backdrop.kt")
                bundledFailed = true
                null
            }
        }

        /** The recipe as the server sent it: used from now on and kept for the next start */
        fun received(
            context: Context,
            text: String,
        ) {
            val recipe =
                try {
                    parse(text)
                } catch (e: Exception) {
                    Timber.w(e, "The server's backdrop recipe could not be read; keeping the current one")
                    return
                }
            if (recipe.tiles.isEmpty()) return
            savedRead = true
            if (recipe != fromServer) {
                Snapshot.withMutableSnapshot { fromServer = recipe }
                try {
                    File(context.filesDir, SAVED).writeText(text)
                } catch (e: Exception) {
                    Timber.w(e, "Could not save the backdrop recipe")
                }
            }
        }

        private val json = Json { ignoreUnknownKeys = true }

        // What a layout can have a background of its own with (OWN in background.py of media-image-matcher)
        private val OWN_FIELDS = setOf("width", "canvas", "picture", "smooth", "layers")

        internal fun parse(text: String): BackdropRecipe = parse(json.parseToJsonElement(text).jsonObject)

        private fun parse(root: JsonObject): BackdropRecipe {
            val file = json.decodeFromJsonElement<RecipeFile>(root)
            val rawDefaults = root["tile_defaults"]?.jsonObject ?: JsonObject(emptyMap())
            // "left": null is how the server tells apps that only know the old places to keep the
            // recipe they have
            val byThePicture = rawDefaults["left"].let { it == null || it is JsonNull }
            val defaults = if (byThePicture) JsonObject(rawDefaults - "left") else rawDefaults
            val picture = file.picture.let { RecipePicture(it.left, it.top, it.width) }

            fun tileOf(raw: JsonObject): TileJson =
                json.decodeFromJsonElement<TileJson>(JsonObject(defaults + raw)).let {
                    if (byThePicture) it.onScreen(picture) else it
                }

            val groupLayer = file.layers.firstOrNull { it.fade != null }
            val tiles =
                file.layers.flatMap { layer ->
                    val isGroup = layer === groupLayer
                    val layerBlend = blendList(layer.blend)
                    layer.tiles
                        .map { tileOf(it) }
                        .filter { !it.off }
                        .map { t ->
                            val own = blendOf(t.blend).map { (mode, part) -> mode to part * t.opacity }
                            t.toTile(
                                layers =
                                    if (isGroup) {
                                        own
                                    } else {
                                        // On top: the layer's own blend modes, at the tile's strength
                                        layerBlend.map { (mode, part) -> mode to (part * t.opacity).coerceIn(0f, 1f) }
                                    },
                                onTop = !isGroup,
                                flatEdgeOpacity = if (!isGroup && layer.withoutFlatEdges) 0f else t.flatEdgeOpacity,
                            )
                        }
                }
            val tint = file.client?.edgeTint
            val layoutsJson = (root["client"] as? JsonObject)?.get("layouts") as? JsonObject
            return BackdropRecipe(
                version = file.recipe,
                width = file.width,
                smooth = file.smooth,
                picture = picture,
                tiles = tiles,
                groupLayers = groupLayer?.let { blendList(it.blend) } ?: listOf(BlendMode.SrcOver to 1f),
                groupFade =
                    groupLayer?.fade?.let { f ->
                        GroupFade(
                            centerX = f.centre.getOrElse(0) { 1f },
                            centerY = f.centre.getOrElse(1) { 0.3f },
                            width = f.size.getOrElse(0) { 1f },
                            height = f.size.getOrElse(1) { 1f },
                            stops = f.stops.mapNotNull { s -> if (s.size >= 2) s[0] to s[1] else null },
                        )
                    },
                flatEdgeStrip = file.flatEdge.strip,
                flatEdgeTolerance = file.flatEdge.tolerance,
                flatEdgeDarkLevel = file.flatEdge.darkLevel,
                flatEdgeDarkTolerance = file.flatEdge.darkTolerance,
                edgeTint = tint?.opacity,
                edgeTintSolid = tint?.solid,
                edgeTintReach = tint?.reach,
                layouts = BackdropLayouts.parse(layoutsJson),
                layoutsJson = layoutsJson,
                backgrounds = backgroundsOf(root),
                vignettes = BackdropVignettes.parse((root["client"] as? JsonObject)?.get("vignettes")),
            )
        }

        // "backgrounds": { "screensaver": { "picture": …, "layers": [ … ] } }: each one laid over the
        // rest of the recipe, as the server does. Its layers replace all the shared ones. One that
        // cannot be read (or has no tiles) is left out, so that layout bakes with the shared tiles
        private fun backgroundsOf(root: JsonObject): Map<String, BackdropRecipe> {
            val own = root["backgrounds"] as? JsonObject ?: return emptyMap()
            val shared = JsonObject(root - "backgrounds")
            return own
                .filterKeys { it != "comment" && LAYOUT_NAME.matches(it) }
                .mapNotNull { (name, value) ->
                    val fields = (value as? JsonObject)?.filterKeys { it in OWN_FIELDS } ?: return@mapNotNull null
                    try {
                        parse(JsonObject(shared + fields)).takeIf { it.tiles.isNotEmpty() }?.let { name to it }
                    } catch (e: Exception) {
                        Timber.w(e, "Could not read the backdrop recipe's background for %s", name)
                        null
                    }
                }.toMap()
        }

        private val LAYOUT_NAME = Regex("^[a-z]{1,20}$")

        // The image is 16:9 like the screen, so its width is the same share across as its height
        // is down
        private fun TileJson.onScreen(picture: RecipePicture): TileJson {
            val across: Float
            val down: Float
            when (reflects?.lowercase()) {
                "left" -> {
                    across = -distance - width
                    down = 0.5f + offset - height / 2f
                }

                "right" -> {
                    across = 1f + distance
                    down = 0.5f + offset - height / 2f
                }

                "bottom" -> {
                    across = 0.5f + offset - width / 2f
                    down = 1f + distance
                }

                else -> {
                    across = x
                    down = y
                }
            }
            return copy(
                left = picture.left + across * picture.width,
                top = picture.top + down * picture.width,
                width = width * picture.width,
                height = height * picture.width,
            )
        }

        // "overlay", or [["overlay", 1], ["soft-light", 0.9]]
        private fun blendOf(element: JsonElement?): List<Pair<BlendMode, Float>> =
            when (element) {
                null -> listOf(BlendMode.SrcOver to 1f)
                is JsonPrimitive -> listOf(cssBlend(element.contentOrNull) to 1f)
                is JsonArray -> blendList(element.map { it.jsonArray })
                else -> listOf(BlendMode.SrcOver to 1f)
            }

        private fun blendList(entries: List<JsonArray>): List<Pair<BlendMode, Float>> =
            entries.mapNotNull { entry ->
                val mode = entry.getOrNull(0)?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val opacity = entry.getOrNull(1)?.jsonPrimitive?.floatOrNull ?: 1f
                cssBlend(mode) to opacity.coerceIn(0f, 1f)
            }

        private fun TileJson.toTile(
            layers: List<Pair<BlendMode, Float>>,
            onTop: Boolean,
            flatEdgeOpacity: Float,
        ): Tile =
            Tile(
                reflects =
                    when (reflects?.lowercase()) {
                        "left" -> ImageEdge.LEFT
                        "right" -> ImageEdge.RIGHT
                        "bottom" -> ImageEdge.BOTTOM
                        else -> null
                    },
                left = left,
                top = top,
                width = width,
                height = height,
                flip = 'x' in mirror.lowercase(),
                flipVertical = 'y' in mirror.lowercase(),
                rotation = rotation,
                skewX = skew.getOrElse(0) { 0f },
                skewY = skew.getOrElse(1) { 0f },
                stretch =
                    stretch?.let { s ->
                        val edge =
                            when (
                                s
                                    .getOrNull(0)
                                    ?.jsonPrimitive
                                    ?.contentOrNull
                                    ?.lowercase()
                            ) {
                                "left" -> StretchEdge.LEFT
                                "right" -> StretchEdge.RIGHT
                                "top" -> StretchEdge.TOP
                                "bottom" -> StretchEdge.BOTTOM
                                else -> null
                            }
                        val strength = s.getOrNull(1)?.jsonPrimitive?.floatOrNull
                        if (edge != null && strength != null) Stretch(edge, strength) else null
                    },
                resolution = resolution.coerceAtLeast(1),
                smooth = smooth,
                feather =
                    if (feather.size >= 4) Feather(feather[0], feather[1], feather[2], feather[3]) else null,
                layers = layers,
                onTop = onTop,
                flatEdgeOpacity = flatEdgeOpacity,
            )
    }
}

/** The recipe in use; null when none can be read */
@Composable
internal fun rememberBackdropRecipe(): BackdropRecipe? {
    val context = LocalContext.current
    // Read on every composition: the server's recipe is state, so a new one is picked up
    return BackdropRecipe.get(context.applicationContext)
}

/** A CSS mix-blend-mode name as a Compose blend mode; unknown names draw normally */
internal fun cssBlend(name: String?): BlendMode =
    when (name?.lowercase()) {
        "multiply" -> BlendMode.Multiply
        "screen" -> BlendMode.Screen
        "overlay" -> BlendMode.Overlay
        "darken" -> BlendMode.Darken
        "lighten" -> BlendMode.Lighten
        "color-dodge" -> BlendMode.ColorDodge
        "color-burn" -> BlendMode.ColorBurn
        "hard-light" -> BlendMode.Hardlight
        "soft-light" -> BlendMode.Softlight
        "difference" -> BlendMode.Difference
        "exclusion" -> BlendMode.Exclusion
        "hue" -> BlendMode.Hue
        "saturation" -> BlendMode.Saturation
        "color" -> BlendMode.Color
        "luminosity" -> BlendMode.Luminosity
        else -> BlendMode.SrcOver
    }

@Serializable
private data class RecipeFile(
    val recipe: Int = 0,
    val width: Int = 390,
    val smooth: Float = 0f,
    val picture: PictureJson = PictureJson(),
    @kotlinx.serialization.SerialName("flat_edge")
    val flatEdge: FlatEdgeJson = FlatEdgeJson(),
    val layers: List<LayerJson> = emptyList(),
    val client: ClientJson? = null,
)

@Serializable
private data class PictureJson(
    val left: Float = 0.44f,
    val top: Float = 0f,
    val width: Float = 0.6f,
)

@Serializable
private data class FlatEdgeJson(
    val strip: Float = 3f / 1920f,
    val tolerance: Float = 8f,
    @kotlinx.serialization.SerialName("dark_level")
    val darkLevel: Float = 40f,
    @kotlinx.serialization.SerialName("dark_tolerance")
    val darkTolerance: Float = 3f,
)

@Serializable
private data class LayerJson(
    val name: String = "",
    val blend: List<JsonArray> = emptyList(),
    val fade: FadeJson? = null,
    @kotlinx.serialization.SerialName("without_flat_edges")
    val withoutFlatEdges: Boolean = false,
    val tiles: List<JsonObject> = emptyList(),
)

@Serializable
private data class FadeJson(
    val centre: List<Float> = emptyList(),
    val size: List<Float> = emptyList(),
    val stops: List<List<Float>> = emptyList(),
)

@Serializable
private data class ClientJson(
    @kotlinx.serialization.SerialName("edge_tint")
    val edgeTint: EdgeTintJson? = null,
)

@Serializable
private data class EdgeTintJson(
    val opacity: Float? = null,
    val solid: Float? = null,
    val reach: Float? = null,
)

@Serializable
private data class TileJson(
    val off: Boolean = false,
    val reflects: String? = null,
    val x: Float = 0f,
    val y: Float = 0f,
    val distance: Float = 0f,
    val offset: Float = 0f,
    val left: Float = 0f,
    val top: Float = 0f,
    val width: Float = 1f,
    val height: Float = 1f,
    val mirror: String = "",
    val rotation: Float = 0f,
    val skew: List<Float> = emptyList(),
    val stretch: JsonArray? = null,
    val resolution: Int = 64,
    val smooth: Float = 0f,
    val feather: List<Float> = emptyList(),
    val blend: JsonElement? = null,
    val opacity: Float = 1f,
    @kotlinx.serialization.SerialName("flat_edge_opacity")
    val flatEdgeOpacity: Float = 1f,
)
