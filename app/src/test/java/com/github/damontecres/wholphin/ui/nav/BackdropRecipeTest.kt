package com.github.damontecres.wholphin.ui.nav

import androidx.compose.ui.graphics.BlendMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackdropRecipeTest {
    private val recipe =
        BackdropRecipe.parse(File("src/main/assets/backdrop/background.json").readText())

    @Test
    fun readsTheGroupAndTheTilesOnTop() {
        assertTrue(recipe.tiles.any { !it.onTop })
        assertTrue(recipe.tiles.any { it.onTop })
        assertNotNull(recipe.groupFade)
        assertTrue(recipe.groupLayers.isNotEmpty())
    }

    @Test
    fun tilesOnTopUseTheirLayersBlendModes() {
        val main = recipe.tiles.first { it.onTop }
        assertTrue(main.layers.all { (mode, _) -> mode != BlendMode.SrcOver })
        assertEquals(0f, main.flatEdgeOpacity)
    }

    @Test
    fun mirrorAndFeatherAreReadAsOnScreen() {
        val reflecting = recipe.tiles.filter { it.reflects != null }
        assertTrue(reflecting.isNotEmpty())
        assertTrue(reflecting.all { it.flip || it.flipVertical })
        assertTrue(recipe.tiles.all { it.feather != null })
    }
}
