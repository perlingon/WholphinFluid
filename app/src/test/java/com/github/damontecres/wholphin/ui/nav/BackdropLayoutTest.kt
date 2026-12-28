package com.github.damontecres.wholphin.ui.nav

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackdropLayoutTest {
    private val bundled =
        BackdropRecipe.parse(File("src/main/assets/backdrop/background.json").readText())

    // Screens: 16:9, 21:9 (as wide as 3840x1608), 4:3 and 32:9
    private val screens = listOf(960.dp to 540.dp, 1290.dp to 540.dp, 720.dp to 540.dp, 1920.dp to 540.dp)

    // The rules FluidLayout had before it read the recipe
    private fun oldWidth(
        vw: Dp,
        vh: Dp,
        wide: Boolean,
        small: Boolean,
    ): Dp {
        val widthMin = vw * 0.3f
        if (wide) return (vh * 1.6f).coerceIn(widthMin, vw * 0.72f)
        val width = (vh * 1.36f).coerceIn(widthMin, vw * 0.78f)
        return if (small) width * 0.93f else width
    }

    private fun oldRight(
        vw: Dp,
        vh: Dp,
    ): Dp {
        val extra = (vw - vh * (16f / 9f)).coerceAtLeast(0.dp)
        return (extra * 0.2f - vw * 0.04f).coerceIn(vw * -0.6f, vw * 0.33f)
    }

    private fun assertSame(
        expected: Dp,
        actual: Dp,
    ) = assertEquals(expected.value, actual.value, 0.5f)

    @Test
    fun todaysValuesMatchTheOldRules() {
        for ((vw, vh) in screens) {
            val layouts = BackdropLayouts.DEFAULT
            assertSame(oldWidth(vw, vh, wide = false, small = false), layouts.of(BackdropSize.USUAL).place(vw, vh).width)
            assertSame(oldWidth(vw, vh, wide = false, small = true), layouts.of(BackdropSize.SMALL).place(vw, vh).width)
            assertSame(oldWidth(vw, vh, wide = true, small = false), layouts.of(BackdropSize.WIDE).place(vw, vh).width)
            assertSame(oldWidth(vw, vh, wide = false, small = false), layouts.of(BackdropSize.SERIES).place(vw, vh).width)
            for (size in BackdropSize.entries) {
                assertSame(oldRight(vw, vh), layouts.of(size).place(vw, vh).right)
                assertSame(0.dp, layouts.of(size).place(vw, vh).top)
            }
        }
    }

    @Test
    fun theBundledRecipeLooksLikeTodaysValues() {
        for ((vw, vh) in screens) {
            for (size in BackdropSize.entries) {
                val expected = BackdropLayouts.DEFAULT.of(size).place(vw, vh)
                val actual = bundled.layouts.of(size).place(vw, vh)
                assertSame(expected.width, actual.width)
                assertSame(expected.right, actual.right)
                assertSame(expected.top, actual.top)
                assertFalse(
                    bundled.layouts
                        .of(size)
                        .mask.isOn,
                )
            }
            assertSame(
                BackdropLayouts.DEFAULT.screensaver
                    .place(vw, vh)
                    .width,
                bundled.layouts.screensaver
                    .place(vw, vh)
                    .width,
            )
        }
    }

    @Test
    fun masksAreAskedForAsBefore() {
        val library = bundled.layouts.of(BackdropSize.USUAL)
        // 16:9: the usual picture, with no extra parameters
        val usual = library.maskRequests(960.dp, 540.dp)
        assertEquals(listOf("left,bottom"), usual.map { it.fade })
        assertTrue(usual.single().query.isEmpty())
        // 21:9: room beside the picture, so that side is faded too, and the usual one until then
        val wide = library.maskRequests(1290.dp, 540.dp)
        assertEquals(listOf("left,right,bottom", "left,bottom"), wide.map { it.fade })
        assertEquals(listOf("fade" to "left,right,bottom"), wide.first().query)

        val screensaver = bundled.layouts.screensaver
        // 16:9: the original picture, the server is not asked
        assertTrue(screensaver.maskRequests(960.dp, 540.dp).isEmpty())
        val middle = screensaver.maskRequests(1290.dp, 540.dp).single()
        assertEquals(listOf("fade" to "left,right", "placement" to "center"), middle.query)
    }

    @Test
    fun missingLayoutsAndFieldsUseTheFallback() {
        val recipe =
            BackdropRecipe.parse(
                """{"layers": [{"name": "tiles", "tiles": [{}]}],
                "client": {"layouts": {"detail": {"width": {"height": 1.5}}, "home": {"placement": "center"}}}}""",
            )
        val detail = recipe.layouts.of(BackdropSize.WIDE)
        assertEquals(1.5f, detail.widthHeight)
        assertEquals(BackdropLayout.DETAIL.widthMax, detail.widthMax)
        assertEquals(BackdropLayout.DETAIL.rightMax, detail.rightMax)
        // Another placement brings its own default masks
        assertEquals("none", recipe.layouts.of(BackdropSize.SMALL).fadeEdge)
        assertEquals(BackdropLayout.LIBRARY, recipe.layouts.of(BackdropSize.USUAL))
        assertNull(recipe.layouts.series)

        // A server recipe without layouts gets the bundled ones
        val older = BackdropRecipe.parse("""{"layers": [{"name": "tiles", "tiles": [{}]}]}""")
        assertEquals(bundled.layouts, older.over(bundled).layouts)
    }

    @Test
    fun oneFixedPlaceForEveryScreen() {
        val layout =
            BackdropLayout.parse(
                kotlinx.serialization.json.Json
                    .parseToJsonElement("""{"left": 0.4, "top": 0.1, "width": 0.6}""")
                    as kotlinx.serialization.json.JsonObject,
                BackdropLayout.LIBRARY,
            )!!
        // 21:9: the 16:9 area is 960 wide at the right edge
        val place = layout.place(1290.dp, 540.dp)
        assertSame(576.dp, place.width)
        assertSame(1290.dp - (330.dp + 384.dp) - 576.dp, place.right)
        assertSame(54.dp, place.top)
    }

    @Test
    fun pageMaskIsSmoothstep() {
        val side = PageMask.Side(gone = 0.1f, whole = 0.3f)
        assertEquals(0f, side.strength(0.05f))
        assertEquals(0.5f, side.strength(0.2f), 0.0001f)
        assertEquals(1f, side.strength(0.5f))
        assertFalse(PageMask.Side(0f, 0f).isOn)
    }

    @Test
    fun theLayoutsNameGoesWithTheMask() {
        val layouts = bundled.layouts
        assertEquals("home", layouts.nameOf(BackdropSize.SMALL))
        assertEquals("library", layouts.nameOf(BackdropSize.USUAL))
        assertEquals("detail", layouts.nameOf(BackdropSize.WIDE))
        assertEquals("series", layouts.nameOf(BackdropSize.SERIES))
        // A recipe without a series layout: series pages are the library's
        assertEquals("library", BackdropLayouts().nameOf(BackdropSize.SERIES))

        val wide = layouts.library.maskRequests(1290.dp, 540.dp, "library")
        assertEquals(listOf("fade" to "left,right,bottom", "layout" to "library"), wide.first().query)
        assertEquals(listOf("layout" to "library"), wide.last().query)
        val middle = layouts.screensaver.maskRequests(1290.dp, 540.dp, BackdropLayouts.SCREENSAVER).single()
        assertEquals(listOf("fade" to "left,right", "placement" to "center", "layout" to "screensaver"), middle.query)
    }
}
