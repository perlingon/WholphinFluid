package com.github.damontecres.wholphin.services

import androidx.compose.ui.graphics.Color
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropMaskServiceTest {
    private val id = "0123456789abcdef0123456789abcdef"

    @Test
    fun readsItemAndTagFromABackdropUrl() {
        assertEquals(
            id to "abc123",
            BackdropMaskService.parse("http://server:8096/Items/$id/Images/Backdrop?fillWidth=1600&quality=96&tag=abc123"),
        )
    }

    @Test
    fun readsAnIndexedBackdropBehindAPathPrefix() {
        assertEquals(
            id to "def",
            BackdropMaskService.parse("https://host/jellyfin/Items/01234567-89ab-cdef-0123-456789abcdef/Images/Backdrop/2?tag=def"),
        )
    }

    @Test
    fun leavesOutOtherPictures() {
        assertNull(BackdropMaskService.parse("http://server/Items/$id/Images/Primary?tag=abc"))
        assertNull(BackdropMaskService.parse("http://server/Items/$id/Images/Backdrop"))
        assertNull(BackdropMaskService.parse("https://image.tmdb.org/t/p/original/x.jpg"))
        assertNull(BackdropMaskService.parse(null))
    }

    @Test
    fun readsTheColourOfASolidSide() {
        assertEquals(Color(0xFF102030), BackdropMaskService.parseColor("#102030"))
        assertNull(BackdropMaskService.parseColor("102030"))
        assertNull(BackdropMaskService.parseColor("#10203g"))
        assertNull(BackdropMaskService.parseColor(null))
    }

    @Test
    fun leavesAFinishedPictureAloneForAWhileAfterItCouldNotBeFetched() {
        val mask =
            BackdropMask(
                version = "broken-1",
                mirror = false,
                shift = 0f,
                baseUrl = "http://server/BackdropPicker/Mask/$id".toHttpUrl(),
            )
        assertEquals(mask, BrokenBackdropMasks.usable(mask, now = 0L))
        BrokenBackdropMasks.add(mask, now = 0L)
        assertNull(BrokenBackdropMasks.usable(mask, now = 60_000L))
        assertEquals(mask, BrokenBackdropMasks.usable(mask, now = 120_000L))
    }

    @Test
    fun `a flat edge or a fill layer counts as flat edged`() {
        assertTrue(BackdropMaskService.isFlatEdged(listOf("bottom"), listOf("tiles")))
        assertTrue(BackdropMaskService.isFlatEdged(emptyList(), listOf("fill")))
        assertFalse(BackdropMaskService.isFlatEdged(emptyList(), listOf("tiles")))
    }
}
