package com.github.damontecres.wholphin.ui.nav

import androidx.compose.ui.graphics.Color
import com.github.damontecres.wholphin.preferences.AppThemeColors
import com.github.damontecres.wholphin.ui.theme.FluidTheme
import com.github.damontecres.wholphin.ui.theme.fluidThemeColors
import com.github.damontecres.wholphin.ui.theme.fluidThemeFor
import com.github.damontecres.wholphin.ui.theme.resolved
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import timber.log.Timber

/** Where one of the three colour glows sits (shares of the screen) and how strong it is */
@Serializable
internal data class GlowSpot(
    val at: List<Float>,
    val opacity: Float,
) {
    val x get() = at.getOrElse(0) { 0f }
    val y get() = at.getOrElse(1) { 0f }
}

// The alphas the colours are picked with (see BackdropService), which a spot's opacity replaces
private const val PICKED_PRIMARY = 0.4f
private const val PICKED_SECONDARY = 0.4f
private const val PICKED_TERTIARY = 0.35f

/** `client.glow`: the colour glows behind the picture. The defaults are the app's own values */
@Serializable
internal data class GlowSpec(
    // 1 = upstream's look, higher = more colour, 0 = no glow. The theme scales it
    val strength: Float = 5.1f,
    // Darkest and brightest a glow colour may be, 0 to 1
    val brightness: List<Float> = listOf(0.05f, 0.9f),
    // As a share of the screen's width
    val radius: Float = 0.8f,
    // Bottom right, top left and top right in today's recipe
    val primary: GlowSpot = GlowSpot(listOf(1f, 1f), PICKED_PRIMARY),
    val secondary: GlowSpot = GlowSpot(listOf(0f, 0f), PICKED_SECONDARY),
    val tertiary: GlowSpot = GlowSpot(listOf(1f, 0f), PICKED_TERTIARY),
) {
    val minBrightness get() = brightness.getOrElse(0) { 0.05f }.coerceIn(0f, 1f)
    val maxBrightness get() = brightness.getOrElse(1) { 0.9f }.coerceIn(minBrightness, 1f)

    // How much to scale a picked colour's alpha by, so it follows the spot's opacity
    val primaryScale get() = primary.opacity / PICKED_PRIMARY
    val secondaryScale get() = secondary.opacity / PICKED_SECONDARY
    val tertiaryScale get() = tertiary.opacity / PICKED_TERTIARY
}

/** `client.edge_tint`: a flat edge's colour carried to the screen's edge */
@Serializable
internal data class EdgeTintSpec(
    val opacity: Float = 1f,
    val solid: Float = 0.05f,
    val reach: Float = 0.35f,
)

/** `client.grain`: the film grain over everything (see grainTile and FilmGrain) */
@Serializable
internal data class GrainSpec(
    val opacity: Float = 0.3f,
    // Size of one grain in screen pixels
    val size: Float = 0.28f,
    val contrast: Float = 0.35f,
    val clumping: Float = 0.45f,
    val blend: String = "soft-light",
    // Grains along the side of the repeated square
    val tile: Int = 1024,
    @SerialName("clump_size")
    val clumpSize: Int = 4,
    @SerialName("clump_boost")
    val clumpBoost: Float = 1.6f,
)

/** One of `themes.list` in the recipe: how the background and the glows are in a theme */
@Serializable
internal data class RecipeTheme(
    val name: String = "",
    val colour: Float? = null,
    val lightness: Float? = null,
    val glow: Float? = null,
)

/** The parts of a look, each null where the recipe does not give it */
internal data class LookParts(
    val themes: List<RecipeTheme>? = null,
    val glow: GlowSpec? = null,
    val edgeTint: EdgeTintSpec? = null,
    val grain: GrainSpec? = null,
) {
    /** These parts, and [base]'s for those not given here. Each part is taken whole */
    fun or(base: LookParts) = LookParts(themes ?: base.themes, glow ?: base.glow, edgeTint ?: base.edgeTint, grain ?: base.grain)
}

/** How the backdrop is drawn on one layout */
internal data class BackdropLook(
    val themes: List<RecipeTheme> = emptyList(),
    val glow: GlowSpec = GlowSpec(),
    val edgeTint: EdgeTintSpec = EdgeTintSpec(),
    val grain: GrainSpec = GrainSpec(),
) {
    /** The values behind [theme] here: the recipe's theme of the same name, else the app's */
    fun theme(theme: AppThemeColors): FluidTheme {
        val name = theme.resolved().name
        val own = themes.firstOrNull { it.name.equals(name, ignoreCase = true) }
        val app = fluidThemeFor(theme)
        return FluidTheme(
            surfaceColor = own?.colour ?: app.surfaceColor,
            backgroundLightness = own?.lightness ?: app.backgroundLightness,
            glow = own?.glow ?: app.glow,
        )
    }

    /**
     * The background colour under the glows. [appBackground] is the app's own, which stays when the
     * recipe's theme is the same as the app's
     */
    fun baseColor(
        theme: AppThemeColors,
        highlight: Color,
        appBackground: Color,
    ): Color {
        val values = theme(theme)
        val app = fluidThemeFor(theme)
        return if (values.surfaceColor == app.surfaceColor && values.backgroundLightness == app.backgroundLightness) {
            appBackground
        } else {
            fluidThemeColors(values, highlight).darkScheme.background
        }
    }
}

/**
 * What the client draws itself, per layout: `themes` and `client.glow`, `edge_tint` and `grain` for
 * all of them, and `client.looks.<layout>` for what a layout has of its own instead (the layouts'
 * names are those of client.layouts). Each part replaces the shared one whole
 */
internal data class BackdropLooks(
    val shared: LookParts = LookParts(),
    // Null in a recipe without client.looks, from before it: the bundled recipe's are used then, as
    // the server does (so the screensaver keeps its calm glow)
    val own: Map<String, LookParts>? = null,
) {
    fun of(layout: String?): BackdropLook {
        val parts = (layout?.let { own?.get(it) } ?: LookParts()).or(shared)
        return BackdropLook(
            themes = parts.themes.orEmpty(),
            glow = parts.glow ?: GlowSpec(),
            edgeTint = parts.edgeTint ?: EdgeTintSpec(),
            grain = parts.grain ?: GrainSpec(),
        )
    }

    fun over(base: BackdropLooks) = BackdropLooks(shared.or(base.shared), own ?: base.own)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(root: JsonObject): BackdropLooks {
            val client = root["client"] as? JsonObject
            return BackdropLooks(
                shared = partsOf(client, root["themes"]),
                own =
                    (client?.get("looks") as? JsonObject)
                        ?.mapNotNull { (name, value) ->
                            (value as? JsonObject)?.let { name to partsOf(it, it["themes"]) }
                        }?.toMap(),
            )
        }

        private fun partsOf(
            from: JsonObject?,
            themes: JsonElement?,
        ) = LookParts(
            themes = ((themes as? JsonObject)?.get("list"))?.let { read<List<RecipeTheme>>(it) },
            glow = (from?.get("glow") as? JsonObject)?.let { read<GlowSpec>(it) },
            edgeTint = (from?.get("edge_tint") as? JsonObject)?.let { read<EdgeTintSpec>(it) },
            grain = (from?.get("grain") as? JsonObject)?.let { read<GrainSpec>(it) },
        )

        // A part that cannot be read is left out, so it does not take the rest of the recipe with it
        private inline fun <reified T> read(element: JsonElement): T? =
            try {
                json.decodeFromJsonElement<T>(element)
            } catch (e: IllegalArgumentException) {
                Timber.w(e, "Could not read a part of the backdrop recipe's look")
                null
            }
    }
}
