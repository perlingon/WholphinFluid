package com.github.damontecres.wholphin.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MiddleBackdropTest {
    private fun left(
        offset: Float,
        screenAspect: Float,
    ) = middlePictureLeft(offset, (16f / 9f) / screenAspect)

    @Test
    fun liesInTheMiddleWithoutAnOffset() {
        val width = (16f / 9f) / 2.4f
        assertEquals((1f - width) / 2f, left(0f, 2.4f), 0.0001f)
    }

    @Test
    fun movesByAShareOfItsOwnWidth() {
        val width = (16f / 9f) / 2.4f
        assertEquals(0.1f * width, left(0.1f, 2.4f) - left(0f, 2.4f), 0.0001f)
        assertEquals(-0.1f * width, left(-0.1f, 2.4f) - left(0f, 2.4f), 0.0001f)
    }

    @Test
    fun movesLessWhereThereIsLessRoom() {
        // Halfway between 16:9 and 21:9: half the room, so half the move
        val aspect = (16f / 9f + 21f / 9f) / 2f
        val width = (16f / 9f) / aspect
        assertEquals(0.05f * width, left(0.1f, aspect) - left(0f, aspect), 0.0001f)
        assertEquals(0f, left(0.1f, 16f / 9f), 0.0001f)
    }
}
