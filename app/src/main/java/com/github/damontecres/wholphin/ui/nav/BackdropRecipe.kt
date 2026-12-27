package com.github.damontecres.wholphin.ui.nav

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.platform.LocalContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber

/**
 * The recipe for the baked background, read from assets/backdrop/background.json. That file is a
 * copy of backdrop_mask/background.json in media-image-matcher, which the server bakes its layers
 * with, so a background baked on the device looks like the server's. Copy it again after a change
 * there. The values in Backdrop.kt are only used when the file cannot be read.
 *
 * How the recipe's layers map onto the device bake: the layer with a `fade` is the group (its
 * tiles blurred together, faded by the ellipse and blended with the layer's blend modes); every
 * other layer's tiles are drawn on top, each with the layer's blend modes times its own opacity
 * (exact when the tile itself is drawn normally, as in today's recipe).
 */
internal data class BackdropRecipe(
    val version: Int,
    val width: Int,
    val smooth: Float,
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
) {
    data class GroupFade(
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float,
        val stops: List<Pair<Float, Float>>,
    )

    companion object {
        private const val ASSET = "backdrop/background.json"

        @Volatile
        private var loaded: BackdropRecipe? = null

        @Volatile
        private var failed = false

        fun get(context: Context): BackdropRecipe? {
            loaded?.let { return it }
            if (failed) return null
            return try {
                val text =
                    context.assets
                        .open(ASSET)
                        .bufferedReader()
                        .use { it.readText() }
                parse(text).also { loaded = it }
            } catch (e: Exception) {
                Timber.w(e, "Could not read the backdrop recipe, using the values in Backdrop.kt")
                failed = true
                null
            }
        }

        private val json = Json { ignoreUnknownKeys = true }

        internal fun parse(text: String): BackdropRecipe {
            val root = json.parseToJsonElement(text).jsonObject
            val file = json.decodeFromJsonElement<RecipeFile>(root)
            val defaults = root["tile_defaults"]?.jsonObject ?: JsonObject(emptyMap())

            fun tileOf(raw: JsonObject): TileJson = json.decodeFromJsonElement(JsonObject(defaults + raw))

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
            return BackdropRecipe(
                version = file.recipe,
                width = file.width,
                smooth = file.smooth,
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

/** The recipe, read once per app run; null when it cannot be read */
@Composable
internal fun rememberBackdropRecipe(): BackdropRecipe? {
    val context = LocalContext.current
    return remember { BackdropRecipe.get(context.applicationContext) }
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
    @kotlinx.serialization.SerialName("flat_edge")
    val flatEdge: FlatEdgeJson = FlatEdgeJson(),
    val layers: List<LayerJson> = emptyList(),
    val client: ClientJson? = null,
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
