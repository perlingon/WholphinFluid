package com.github.damontecres.wholphin.ui.nav

import androidx.compose.ui.graphics.BlendMode
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackdropVignettesTest {
    private fun parse(text: String) = BackdropVignettes.parse(Json.parseToJsonElement(text))

    @Test
    fun `the bundled recipe has the same lists as the values in the code`() {
        val bundled = BackdropRecipe.parse(File("src/main/assets/backdrop/background.json").readText())
        assertEquals(BackdropVignettes.DEFAULT, bundled.vignettes)
    }

    @Test
    fun `a layout's own list replaces the general one, also when empty`() {
        val vignettes =
            parse(
                """{"comment": "x",
                   "general": [{"centre": [0.5, 0], "radius": 1, "blend": "multiply",
                                "stops": [{"at": 1, "darkness": 0.5}, {"at": 0, "darkness": 0}]}],
                   "home": []}""",
            )!!
        assertTrue(vignettes.of("home").isEmpty())
        val general = vignettes.of("detail").single()
        assertEquals(BlendMode.Multiply, general.blendMode)
        assertEquals(listOf(0f to 0f, 1f to 0.5f), general.stops)
    }

    @Test
    fun `vignettes that are off or incomplete are left out`() {
        val stops = """"stops": [{"at": 0, "darkness": 0}, {"at": 1, "darkness": 1}]"""
        val vignettes =
            parse(
                """{"general": [
                     {"off": true, "centre": [0, 0], "radius": 1, $stops},
                     {"centre": [0, 0], "radius": 0, $stops},
                     {"radius": 1, $stops}
                   ]}""",
            )!!
        assertTrue(vignettes.general.isEmpty())
    }

    @Test
    fun `a recipe without lists leaves them to the bundled one`() {
        assertNull(BackdropVignettes.parse(null))
    }

    @Test
    fun `flat edges make a vignette as much fainter as it says, else it is unchanged`() {
        val stops = """"stops": [{"at": 0, "darkness": 0}, {"at": 1, "darkness": 0.8}]"""
        val vignettes =
            parse(
                """{"general": [
                     {"centre": [0, 0], "radius": 1, "flat_edge_opacity": 0.5, $stops},
                     {"centre": [0, 0], "radius": 1, $stops}
                   ]}""",
            )!!.general
        assertEquals(listOf(0.5f, 1f), vignettes.map { it.flatEdgeOpacity })
        assertEquals(vignettes, vignettes.forFlatEdge(false))
        assertEquals(
            listOf(listOf(0f to 0f, 1f to 0.4f), listOf(0f to 0f, 1f to 0.8f)),
            vignettes.forFlatEdge(true).map { it.stops },
        )
    }
}
