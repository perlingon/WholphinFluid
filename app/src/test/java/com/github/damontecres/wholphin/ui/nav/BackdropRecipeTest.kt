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

    private fun tile(
        place: String,
        defaults: String = "",
    ): Tile =
        BackdropRecipe
            .parse(
                """{"picture": {"left": 0.4, "top": 0.1, "width": 0.5}, "tile_defaults": {$defaults},
                "layers": [{"name": "tiles", "blend": [["normal", 1]], "tiles": [{$place}]}]}""",
            ).tiles
            .single()

    private fun assertPlace(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        tile: Tile,
    ) {
        assertEquals(left, tile.left, 0.0001f)
        assertEquals(top, tile.top, 0.0001f)
        assertEquals(width, tile.width, 0.0001f)
        assertEquals(height, tile.height, 0.0001f)
    }

    @Test
    fun tilesArePlacedFromTheImage() {
        assertPlace(0.5f, -0.1f, 0.5f, 0.5f, tile(""""x": 0.2, "y": -0.4"""))
        assertPlace(-0.2f, 0.3f, 0.5f, 0.5f, tile(""""reflects": "left", "distance": 0.2, "offset": 0.4"""))
        assertPlace(0.9f, -0.15f, 0.5f, 1f, tile(""""reflects": "right", "height": 2"""))
        assertPlace(0.1f, 0.6f, 1f, 0.5f, tile(""""reflects": "bottom", "width": 2, "offset": -0.1"""))
    }

    @Test
    fun placesOnTheScreenInOlderRecipesStillWork() {
        val older = """"left": 0, "top": 0, "width": 1, "height": 1"""
        assertPlace(0.66f, -0.3f, 0.45f, 1f, tile(""""reflects": "right", "left": 0.66, "top": -0.3, "width": 0.45""", older))
        // How the server sends the new ones, so that apps that only know the older keep theirs
        assertPlace(0.9f, 0.1f, 0.5f, 0.5f, tile(""""reflects": "right"""", """"left": null, "distance": 0"""))
    }

    @Test
    fun theTilesFollowTheImage() {
        // Half as wide a screen for the tiles when the image is half as wide as in the recipe
        val screen = recipeScreen(RecipePicture(left = 0.4f, top = 0f, width = 0.6f), 1000f, 0.5f, 0.8f)
        assertEquals(500f, screen.width, 0.01f)
        assertEquals(281.25f, screen.height, 0.01f)
        assertEquals(500f, screen.left + 0.4f * screen.width, 0.01f)
        assertEquals(0f, screen.top, 0.01f)
    }
}
