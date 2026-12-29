package com.github.damontecres.wholphin.ui.nav

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlin.math.sqrt

/**
 * One vignette: black that grows outwards from a centre, placed on the screen. From
 * `client.vignettes` in the recipe (see "Vinjetter" in backdrop_mask/README.md in
 * media-image-matcher).
 *
 * @param centerX the centre as a share of the screen's width
 * @param centerY the centre as a share of the screen's height
 * @param radius as a share of the screen's diagonal
 * @param stops "position to darkness": the share of the way from the centre to the radius, and how
 * black it is there (0 = untouched, 1 = black). Past the last one it stays as dark
 * @param blendMode how it blends with everything drawn under it
 * @param flatEdgeOpacity the share of the darkness that is left when the picture has a flat edge or
 * stands on one colour, see [forFlatEdge]
 */
internal data class BackdropVignette(
    val centerX: Float,
    val centerY: Float,
    val radius: Float,
    val stops: List<Pair<Float, Float>>,
    val blendMode: BlendMode = BlendMode.SrcOver,
    val flatEdgeOpacity: Float = 1f,
)

/**
 * These vignettes as drawn over a picture: when [flat] (an edge of it is one flat colour, or it
 * stands on one) each is as much fainter as its flatEdgeOpacity says
 */
internal fun List<BackdropVignette>.forFlatEdge(flat: Boolean): List<BackdropVignette> =
    if (!flat) {
        this
    } else {
        map { vignette ->
            vignette.copy(stops = vignette.stops.map { (position, darkness) -> position to darkness * vignette.flatEdgeOpacity })
        }
    }

/**
 * The vignette lists by name: `general`, and one for each layout (the names in client.layouts)
 * that does not use the general one. A list of its own replaces the general one, and an empty list
 * means no vignettes
 */
internal data class BackdropVignettes(
    val general: List<BackdropVignette>,
    val own: Map<String, List<BackdropVignette>> = emptyMap(),
) {
    fun of(layout: String?): List<BackdropVignette> = own[layout] ?: general

    companion object {
        /** Used when neither the server's recipe nor the bundled copy can be read */
        val DEFAULT =
            BackdropVignettes(
                general =
                    listOf(
                        BackdropVignette(
                            centerX = 0.7f,
                            centerY = 0.2f,
                            radius = 0.68f,
                            stops = listOf(0f to 0f, 0.27f to 0f, 0.65f to 0.5f, 1f to 0.7f),
                            blendMode = BlendMode.Overlay,
                            flatEdgeOpacity = 0.5f,
                        ),
                    ),
                own =
                    mapOf(
                        BackdropLayouts.SCREENSAVER to
                            listOf(
                                BackdropVignette(
                                    centerX = 0.5f,
                                    centerY = 0.5f,
                                    radius = 0.58f,
                                    stops = listOf(0f to 0f, 0.85f to 0.25f),
                                    blendMode = BlendMode.Multiply,
                                ),
                            ),
                    ),
            )

        /**
         * `client.vignettes` from a recipe; null when there is none (an older recipe), so the
         * bundled one is used instead. A vignette that is off or cannot be read is left out
         */
        fun parse(raw: JsonElement?): BackdropVignettes? {
            val lists =
                (raw as? JsonObject)
                    ?.filterKeys { it != "comment" }
                    ?.mapNotNull { (name, value) ->
                        (value as? JsonArray)?.let { list -> name to list.mapNotNull(::vignette) }
                    }?.toMap()
                    ?: return null
            return BackdropVignettes(general = lists["general"].orEmpty(), own = lists - "general")
        }

        private fun vignette(raw: JsonElement): BackdropVignette? {
            val v = raw as? JsonObject ?: return null
            if ((v["off"] as? JsonPrimitive)?.booleanOrNull == true) return null
            val centre = v["centre"] as? JsonArray ?: return null
            val radius = number(v["radius"]) ?: return null
            val stops =
                (v["stops"] as? JsonArray)
                    ?.mapNotNull { s ->
                        val stop = s as? JsonObject ?: return@mapNotNull null
                        val at = number(stop["at"]) ?: return@mapNotNull null
                        val darkness = number(stop["darkness"]) ?: return@mapNotNull null
                        at.coerceIn(0f, 1f) to darkness.coerceIn(0f, 1f)
                    }?.sortedBy { it.first }
                    ?: return null
            // A gradient needs a radius and two stops
            if (radius <= 0f || stops.size < 2) return null
            return BackdropVignette(
                centerX = number(centre.getOrNull(0)) ?: return null,
                centerY = number(centre.getOrNull(1)) ?: return null,
                radius = radius,
                stops = stops,
                blendMode = cssBlend((v["blend"] as? JsonPrimitive)?.content),
                flatEdgeOpacity = number(v["flat_edge_opacity"])?.coerceIn(0f, 1f) ?: 1f,
            )
        }

        private fun number(element: JsonElement?): Float? = (element as? JsonPrimitive)?.floatOrNull
    }
}

/**
 * Draws one vignette over what is already there.
 *
 * @param screen the size of the screen it is placed on
 * @param origin where the area being drawn into sits on that screen, so a smaller layer (the sharp
 * image) gets the part that falls on it
 * @param mode used instead of the vignette's own blend mode
 */
internal fun DrawScope.drawVignette(
    vignette: BackdropVignette,
    screen: Size,
    origin: Offset,
    isRtl: Boolean,
    mode: BlendMode = vignette.blendMode,
) {
    val diagonal = sqrt(screen.width * screen.width + screen.height * screen.height)
    val centerX = if (isRtl) 1f - vignette.centerX else vignette.centerX
    drawRect(
        brush =
            Brush.radialGradient(
                colorStops =
                    vignette.stops
                        .map { (position, darkness) -> position to Color.Black.copy(alpha = darkness) }
                        .toTypedArray(),
                center = Offset(screen.width * centerX - origin.x, screen.height * vignette.centerY - origin.y),
                radius = diagonal * vignette.radius,
            ),
        blendMode = mode,
    )
}

/**
 * The content with [vignettes] over it, for content that is see-through in places (the server's
 * masked picture). Drawn with its own blend mode, a vignette would paint those parts dark and show
 * the picture's box as a rectangle. So the same colours are put together without touching the
 * alpha, from what each blend mode does with black. Needs a layer of its own (offscreen).
 *
 * Every vignette that changes colours rather than just darkening (overlay, soft-light and the
 * colour modes) draws what is under it twice, so keep those few
 */
internal fun ContentDrawScope.drawContentWithVignettes(
    vignettes: List<BackdropVignette>,
    screen: Size,
    origin: Offset,
    isRtl: Boolean,
) {
    val content = this

    fun draw(count: Int) {
        if (count == 0) {
            content.drawContent()
            return
        }
        val vignette = vignettes[count - 1]
        when (vignette.blendMode) {
            // Black changes nothing in these
            BlendMode.Screen, BlendMode.Lighten, BlendMode.ColorDodge, BlendMode.Difference, BlendMode.Exclusion -> {
                draw(count - 1)
            }

            // c becomes max(0, 2c - 1), c * c, or grey
            BlendMode.Overlay, BlendMode.Softlight, BlendMode.Hue, BlendMode.Saturation, BlendMode.Color -> {
                draw(count - 1)
                // What is there keeps its share outside the vignette, and a copy with the blended
                // colours adds the share inside it
                drawVignette(vignette, screen, origin, isRtl, BlendMode.DstOut)
                val changed =
                    Paint().apply {
                        blendMode = BlendMode.Plus
                        colorFilter =
                            when (vignette.blendMode) {
                                BlendMode.Overlay -> ColorFilter.colorMatrix(OverlayBlack)
                                BlendMode.Softlight -> null
                                else -> ColorFilter.colorMatrix(Grey)
                            }
                    }
                val bounds = Rect(Offset.Zero, size)
                drawIntoCanvas { it.saveLayer(bounds, changed) }
                draw(count - 1)
                if (vignette.blendMode == BlendMode.Softlight) {
                    // Multiplied by itself: the colours once more, made solid so the alpha stays
                    val squared =
                        Paint().apply {
                            blendMode = BlendMode.Modulate
                            colorFilter = ColorFilter.colorMatrix(Solid)
                        }
                    drawIntoCanvas { it.saveLayer(bounds, squared) }
                    draw(count - 1)
                    drawIntoCanvas { it.restore() }
                }
                drawVignette(vignette, screen, origin, isRtl, BlendMode.DstIn)
                drawIntoCanvas { it.restore() }
            }

            // The rest turn towards black, which is black drawn on the content alone
            else -> {
                draw(count - 1)
                drawVignette(vignette, screen, origin, isRtl, BlendMode.SrcAtop)
            }
        }
    }
    draw(vignettes.size)
}

// What BlendMode.Overlay with black does to a colour: c becomes 2c - 1, never below 0
private val OverlayBlack =
    ColorMatrix().apply {
        setToScale(2f, 2f, 2f, 1f)
        for (row in 0..2) this[row, 4] = -255f
    }

// What the hue, saturation and color blend modes leave of a colour under black: its lightness
private val Grey =
    ColorMatrix().apply {
        for (row in 0..2) {
            this[row, 0] = 0.3f
            this[row, 1] = 0.59f
            this[row, 2] = 0.11f
        }
    }

private val Solid =
    ColorMatrix().apply {
        this[3, 3] = 0f
        this[3, 4] = 255f
    }
