package com.github.damontecres.wholphin.ui.nav

import com.github.damontecres.wholphin.preferences.AppThemeColors
import com.github.damontecres.wholphin.ui.theme.fluidThemeFor
import com.github.damontecres.wholphin.ui.theme.fluidThemes
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class BackdropLookTest {
    private val bundled = BackdropRecipe.parse(File("src/main/assets/backdrop/background.json").readText())

    @Test
    fun theBundledRecipeHasTodaysValuesAndACalmScreensaver() {
        val shared = bundled.looks.of(BackdropLayouts.HOME)
        assertEquals(GlowSpec(), shared.glow)
        assertEquals(EdgeTintSpec(), shared.edgeTint)
        assertEquals(GrainSpec(), shared.grain)
        fluidThemes.forEach { assertEquals(fluidThemeFor(it), shared.theme(it)) }
        val screensaver = bundled.looks.of(BackdropLayouts.SCREENSAVER)
        assertEquals(GlowSpec(strength = 0.5f), screensaver.glow)
        assertEquals(shared.copy(glow = screensaver.glow), screensaver)
    }

    @Test
    fun eachPartOfALayoutsLookReplacesTheSharedOne() {
        val looks =
            BackdropRecipe
                .parse(
                    """{"themes": {"list": [{"name": "Muted", "colour": 0.5, "lightness": 0.2, "glow": 1}]},
                    "client": {"glow": {"strength": 3}, "grain": {"opacity": 0.1, "size": 0.5},
                    "looks": {"comment": "x", "detail": {"grain": {"opacity": 0.2},
                    "themes": {"list": [{"name": "muted", "glow": 0.1}]}}}}}""",
                ).looks
        val detail = looks.of(BackdropLayouts.DETAIL)
        assertEquals(3f, detail.glow.strength)
        assertEquals(GrainSpec(opacity = 0.2f), detail.grain)
        val muted = fluidThemeFor(AppThemeColors.MUTED)
        assertEquals(muted.copy(glow = 0.1f), detail.theme(AppThemeColors.MUTED))
        assertEquals(0.2f, looks.of(BackdropLayouts.HOME).theme(AppThemeColors.MUTED).backgroundLightness)
    }

    @Test
    fun aRecipeWithoutLooksGetsTheBundledOnes() {
        val old = BackdropRecipe.parse("""{"client": {"glow": {"strength": 4}}}""").over(bundled)
        assertEquals(
            4f,
            old.looks
                .of(BackdropLayouts.HOME)
                .glow.strength,
        )
        assertEquals(
            0.5f,
            old.looks
                .of(BackdropLayouts.SCREENSAVER)
                .glow.strength,
        )
    }

    @Test
    fun emptyLooksMeanTheSharedOnes() {
        val own = BackdropRecipe.parse("""{"client": {"glow": {"strength": 4}, "looks": {}}}""").over(bundled)
        assertEquals(
            4f,
            own.looks
                .of(BackdropLayouts.SCREENSAVER)
                .glow.strength,
        )
    }

    @Test
    fun aBackgroundWithOnlyWidthKeepsTheSharedTiles() {
        val recipe =
            BackdropRecipe.parse(
                """{"width": 390, "backgrounds": {"screensaver": {"width": 640, "canvas": [1, 1]}},
                "layers": [{"name": "tiles", "blend": [["normal", 1]], "tiles": [{}]}]}""",
            )
        val screensaver = recipe.forLayout(BackdropLayouts.SCREENSAVER)
        assertEquals(640, screensaver.width)
        assertEquals(recipe.tiles, screensaver.tiles)
    }
}
