package com.github.damontecres.wholphin.ui.nav

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull

/**
 * Where the sharp backdrop image lies on one kind of page: `client.layouts` in the recipe (see
 * BackdropRecipe), with the rules written in backdrop_mask/README.md in media-image-matcher
 * ("Skärmbakgrunden hos klienten"). With the screen's width B and height H:
 *
 * ```
 * width = width.height × H, at least width.min × B and at most width.max × B
 * right = right.base × B + right.extra × max(0, B − H × 16/9), at least right.min × B and at most right.max × B
 * top   = top × H
 * ```
 *
 * `right` is the gap to the screen's right edge (the left edge on right-to-left screens); below 0
 * the image carries on past the edge.
 *
 * A layout may instead give one place for every screen shape ([fixed]): left, top and width as
 * shares of the largest 16:9 area that fits in the screen's top right corner, measured like the
 * recipe's `picture`.
 *
 * [mask] fades every image on that page alike, on top of the image's own mask.
 *
 * [placement], [fadeEdge], [fadeGap] and [shift] say which finished picture is asked for, with the
 * same words as the mask service (`?placement=&fade=&shift=`): [fadeEdge] when the image reaches the
 * screen's edge, [fadeGap] when there is room beside it (see [maskRequests]). A layout with
 * placement `center` lies in the middle of the screen and has no `right`; its left edge is worked out
 * from the server's offset (see middlePictureLeft).
 */
internal data class BackdropLayout(
    val widthMin: Float,
    val widthHeight: Float,
    val widthMax: Float,
    val rightMin: Float,
    val rightExtra: Float,
    val rightBase: Float,
    val rightMax: Float,
    val top: Float,
    val fixed: Fixed? = null,
    val mask: PageMask = PageMask(),
    val placement: String = PLACEMENT_RIGHT,
    val fadeEdge: String = defaultFadeEdge(placement),
    val fadeGap: String = defaultFadeGap(placement),
    val shift: String = SHIFT_AUTO,
) {
    val isCenter get() = placement == PLACEMENT_CENTER

    /**
     * The finished pictures to ask the server for on a screen [vw] wide and [vh] tall, best first:
     * the gap version when there is room beside the image, then the edge version to show until
     * the server has made that one. Empty when the original picture is to be shown as it is
     * (center with none)
     */
    fun maskRequests(
        vw: Dp,
        vh: Dp,
        layout: String? = null,
    ): List<MaskRequest> {
        val place = place(vw, vh)
        // Half a dp of leeway, so a picture exactly as wide as the screen counts as reaching its edges
        val gap = if (isCenter) place.width < vw - 0.5.dp else place.right > 0.dp
        val edge = MaskRequest(fadeEdge, placement, shift, layout)
        val wanted = if (gap) listOf(MaskRequest(fadeGap, placement, shift, layout), edge) else listOf(edge)
        // A picture in the middle has no usual version to stand in for it
        return (if (isCenter) wanted.take(1) else wanted.distinct()).filterNot { it.isOriginal }
    }

    data class Fixed(
        val left: Float,
        val top: Float,
        val width: Float,
    )

    /** Where the image lands on a screen [vw] wide and [vh] tall */
    fun place(
        vw: Dp,
        vh: Dp,
    ): BackdropPlace {
        fixed?.let { f ->
            val areaWidth = minOf(vw, vh * (16f / 9f))
            val areaLeft = vw - areaWidth
            val width = areaWidth * f.width
            val left = areaLeft + areaWidth * f.left
            return BackdropPlace(width = width, right = vw - left - width, top = areaWidth * (9f / 16f) * f.top)
        }
        val extra = (vw - vh * (16f / 9f)).coerceAtLeast(0.dp)
        val width = (vh * widthHeight).coerceIn(vw * widthMin, vw * maxOf(widthMin, widthMax))
        // In the middle (before the server's offset moves it, see middlePictureLeft)
        if (isCenter) return BackdropPlace(width = width, right = (vw - width) / 2f, top = vh * top)
        val right = (vw * rightBase + extra * rightExtra).coerceIn(vw * rightMin, vw * maxOf(rightMin, rightMax))
        return BackdropPlace(width = width, right = right, top = vh * top)
    }

    companion object {
        const val PLACEMENT_RIGHT = "right"
        const val PLACEMENT_CENTER = "center"
        const val SHIFT_AUTO = "auto"
        const val FADE_NONE = "none"

        // Today's masks, where a layout does not name its own
        fun defaultFadeEdge(placement: String) = if (placement == PLACEMENT_CENTER) FADE_NONE else "left,bottom"

        fun defaultFadeGap(placement: String) = if (placement == PLACEMENT_CENTER) "left,right" else "left,right,bottom"

        // Today's values, used where the recipe has no layout (or leaves a field out). They are
        // the values FluidLayout had before it read the recipe

        /** Movies and series pages listed in a library, and every other page */
        val LIBRARY =
            BackdropLayout(
                widthMin = 0.3f,
                widthHeight = 1.36f,
                widthMax = 0.78f,
                rightMin = -0.6f,
                rightExtra = 0.2f,
                rightBase = -0.04f,
                rightMax = 0.33f,
                top = 0f,
            )

        /**
         * The home page while a card of its current row has focus: 93 % of the library's image.
         * In Figma (Startsida boards, 2026-12-25) it is 674 dp of 734 on 16:9 and 688 of 734 on 21:9
         */
        val HOME =
            LIBRARY.copy(
                widthMin = 0.3f * 0.93f,
                widthHeight = 1.36f * 0.93f,
                widthMax = 0.78f * 0.93f,
            )

        /** The movie page, which allows a wider image than the rest of the app */
        val DETAIL =
            LIBRARY.copy(
                widthHeight = 1.6f,
                widthMax = 0.72f,
            )

        /**
         * The screensaver: in the middle, as tall as the screen (16:9 at its height), never wider
         * than the screen. On a 16:9 screen it fills it, so the original picture is shown
         */
        val SCREENSAVER =
            BackdropLayout(
                widthMin = 0f,
                widthHeight = 16f / 9f,
                widthMax = 1f,
                rightMin = 0f,
                rightExtra = 0f,
                rightBase = 0f,
                rightMax = 0f,
                top = 0f,
                placement = PLACEMENT_CENTER,
            )

        /**
         * One layout from the recipe, with any field it leaves out taken from [fallback]. Null
         * when [raw] is not a layout at all
         */
        fun parse(
            raw: JsonObject?,
            fallback: BackdropLayout,
        ): BackdropLayout? {
            if (raw == null) return null
            val placement = raw.text("placement")?.lowercase() ?: fallback.placement
            val fade = raw["fade"] as? JsonObject
            // Another placement than the fallback's has other default masks
            val samePlacement = placement == fallback.placement
            val masks =
                fallback.copy(
                    placement = placement,
                    fadeEdge = fade?.text("edge") ?: if (samePlacement) fallback.fadeEdge else defaultFadeEdge(placement),
                    fadeGap = fade?.text("gap") ?: if (samePlacement) fallback.fadeGap else defaultFadeGap(placement),
                    shift = raw.text("shift") ?: fallback.shift,
                )
            val width = raw["width"]
            val fixedWidth = (width as? JsonPrimitive)?.floatOrNull
            if (fixedWidth != null) {
                return masks.copy(
                    fixed = Fixed(left = raw.number("left") ?: 0f, top = raw.number("top") ?: 0f, width = fixedWidth),
                    mask = PageMask.parse(raw["mask"] as? JsonObject),
                )
            }
            val w = width as? JsonObject
            val r = raw["right"] as? JsonObject
            return masks.copy(
                widthMin = w?.number("min") ?: fallback.widthMin,
                widthHeight = w?.number("height") ?: fallback.widthHeight,
                widthMax = w?.number("max") ?: fallback.widthMax,
                rightMin = r?.number("min") ?: fallback.rightMin,
                rightExtra = r?.number("extra") ?: fallback.rightExtra,
                rightBase = r?.number("base") ?: fallback.rightBase,
                rightMax = r?.number("max") ?: fallback.rightMax,
                top = raw.number("top") ?: fallback.top,
                fixed = null,
                mask = PageMask.parse(raw["mask"] as? JsonObject),
            )
        }

        private fun JsonObject.number(key: String): Float? = (this[key] as? JsonPrimitive)?.floatOrNull

        private fun JsonObject.text(key: String): String? =
            (this[key] as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
    }
}

/**
 * One finished picture to ask the mask service for. Values the server takes as its default are
 * left out of the address, so the pictures asked for before layouts named them keep their address
 */
internal data class MaskRequest(
    val fade: String,
    val placement: String,
    val shift: String,
    /**
     * The layout's name in client.layouts (see [BackdropLayouts.nameOf]), so the background layers
     * come with that layout's own mirror tiles when the recipe has them (`backgrounds` in the
     * recipe). A layout without its own gets the shared ones, and older servers pass it over
     */
    val layout: String? = null,
) {
    /** center with none: the original picture as it is, which the server is not asked for */
    val isOriginal get() = placement == BackdropLayout.PLACEMENT_CENTER && fade == BackdropLayout.FADE_NONE

    val isCenter get() = placement == BackdropLayout.PLACEMENT_CENTER

    /** The query parameters, without the server's defaults (fade=left,bottom, placement=right, shift=auto) */
    val query: List<Pair<String, String>>
        get() =
            listOfNotNull(
                ("fade" to fade).takeIf { fade != "left,bottom" },
                ("placement" to placement).takeIf { placement != BackdropLayout.PLACEMENT_RIGHT },
                ("shift" to shift).takeIf { shift != BackdropLayout.SHIFT_AUTO },
                layout?.let { "layout" to it },
            )
}

/** The image's place on the screen: its width, the gap to the outer edge and the gap to the top */
internal data class BackdropPlace(
    val width: Dp,
    val right: Dp,
    val top: Dp,
)

/**
 * A page's own fade over the image, one side at a time, in shares of the image's width (left and
 * right) or height (top and bottom): see-through up to [Side.gone] from that side, untouched from
 * [Side.whole], smoothstep in between. A side with whole 0 is left alone
 */
internal data class PageMask(
    val left: Side? = null,
    val right: Side? = null,
    val top: Side? = null,
    val bottom: Side? = null,
) {
    data class Side(
        val gone: Float,
        val whole: Float,
    ) {
        val isOn get() = whole > 0f && whole > gone

        /** How solid the image is at [distance] from this side (a share of its width or height) */
        fun strength(distance: Float): Float {
            val t = ((distance - gone) / (whole - gone)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }

    val isOn get() = listOfNotNull(left, right, top, bottom).any { it.isOn }

    companion object {
        fun parse(raw: JsonObject?): PageMask {
            if (raw == null) return PageMask()

            fun side(key: String): Side? {
                val s = raw[key] as? JsonObject ?: return null
                val gone = (s["gone"] as? JsonPrimitive)?.floatOrNull ?: 0f
                val whole = (s["whole"] as? JsonPrimitive)?.floatOrNull ?: 0f
                return Side(gone, whole).takeIf { it.isOn }
            }
            return PageMask(left = side("left"), right = side("right"), top = side("top"), bottom = side("bottom"))
        }
    }
}

/** The layout for each kind of page. Series pages without a layout of their own use [library] */
internal data class BackdropLayouts(
    val home: BackdropLayout = BackdropLayout.HOME,
    val library: BackdropLayout = BackdropLayout.LIBRARY,
    val detail: BackdropLayout = BackdropLayout.DETAIL,
    val series: BackdropLayout? = null,
    val screensaver: BackdropLayout = BackdropLayout.SCREENSAVER,
) {
    /**
     * The name in client.layouts of the layout used on the page of [size]: series pages without a
     * layout of their own use the library's
     */
    fun nameOf(size: BackdropSize): String =
        when (size) {
            BackdropSize.SMALL -> HOME
            BackdropSize.USUAL -> LIBRARY
            BackdropSize.WIDE -> DETAIL
            BackdropSize.SERIES -> if (series != null) SERIES else LIBRARY
        }

    fun of(size: BackdropSize): BackdropLayout =
        when (size) {
            BackdropSize.SMALL -> home
            BackdropSize.USUAL -> library
            BackdropSize.WIDE -> detail
            BackdropSize.SERIES -> series ?: library
        }

    companion object {
        val DEFAULT = BackdropLayouts()

        // The names in client.layouts
        const val HOME = "home"
        const val LIBRARY = "library"
        const val DETAIL = "detail"
        const val SERIES = "series"
        const val SCREENSAVER = "screensaver"

        /**
         * `client.layouts` from a recipe. A page it leaves out comes from [fallback] (the copy of
         * the recipe bundled with the app, then today's values), and so do fields a layout leaves out
         */
        fun parse(
            raw: JsonObject?,
            fallback: BackdropLayouts = DEFAULT,
        ): BackdropLayouts {
            if (raw == null) return fallback

            fun layout(
                key: String,
                base: BackdropLayout,
            ) = BackdropLayout.parse(raw[key] as? JsonObject, base)
            val library = layout(LIBRARY, fallback.library) ?: fallback.library
            return BackdropLayouts(
                home = layout(HOME, fallback.home) ?: fallback.home,
                library = library,
                detail = layout(DETAIL, fallback.detail) ?: fallback.detail,
                series = layout(SERIES, fallback.series ?: library) ?: fallback.series,
                screensaver = layout(SCREENSAVER, fallback.screensaver) ?: fallback.screensaver,
            )
        }
    }
}

/**
 * Fades what is already drawn in [rect] by [mask], side by side, so the strengths multiply
 * (BlendMode.DstIn). Draw it in a layer of its own, over the image only. The smoothstep is drawn
 * as a gradient through enough stops that the steps don't show
 */
internal fun DrawScope.drawPageMask(
    mask: PageMask,
    rect: Rect,
) {
    if (!mask.isOn || rect.width <= 0f || rect.height <= 0f) return
    val steps = 16

    // Stops from the side inwards, as "share of the way in to how solid"
    fun stops(side: PageMask.Side): List<Pair<Float, Float>> {
        val points = (0..steps).map { side.gone + (side.whole - side.gone) * it / steps }
        return (listOf(0f) + points + listOf(1f))
            .map { it.coerceIn(0f, 1f) }
            .distinct()
            .sorted()
            .map { it to side.strength(it) }
    }

    fun draw(
        side: PageMask.Side?,
        horizontal: Boolean,
        fromEnd: Boolean,
    ) {
        if (side == null || !side.isOn) return
        val inward = stops(side)
        val colorStops =
            (if (fromEnd) inward.map { (at, a) -> 1f - at to a }.reversed() else inward)
                .map { (at, a) -> at to Color.Black.copy(alpha = a) }
                .toTypedArray()
        val brush =
            if (horizontal) {
                Brush.horizontalGradient(*colorStops, startX = rect.left, endX = rect.right)
            } else {
                Brush.verticalGradient(*colorStops, startY = rect.top, endY = rect.bottom)
            }
        drawRect(brush = brush, topLeft = rect.topLeft, size = rect.size, blendMode = BlendMode.DstIn)
    }
    draw(mask.left, horizontal = true, fromEnd = false)
    draw(mask.right, horizontal = true, fromEnd = true)
    draw(mask.top, horizontal = false, fromEnd = false)
    draw(mask.bottom, horizontal = false, fromEnd = true)
}
