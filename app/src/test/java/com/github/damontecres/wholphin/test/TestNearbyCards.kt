package com.github.damontecres.wholphin.test

import com.github.damontecres.wholphin.ui.nav.nearbyCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TestNearbyCards {
    @Test
    fun `The first cards of each row come before the rest`() {
        val cards = nearbyCards(listOf(20, 20, 20), focusedRow = 1, columnIn = { 0 })
        assertEquals(
            listOf(1 to 0, 1 to 1, 1 to 2, 2 to 0, 2 to 1, 2 to 2, 0 to 0, 0 to 1, 0 to 2, 1 to 3),
            cards.take(10),
        )
        assertEquals(30, cards.distinct().size)
        assertEquals(30, cards.size)
    }

    @Test
    fun `Empty rows are passed by`() {
        val cards = nearbyCards(listOf(2, 0, 2, 0, 2), focusedRow = 2, columnIn = { 0 })
        assertEquals(setOf(0, 2, 4), cards.map { it.first }.toSet())
    }

    @Test
    fun `A row starts at the card focus returns to`() {
        val cards = nearbyCards(listOf(1, 6), focusedRow = 0, columnIn = { if (it == 1) 4 else 0 })
        assertEquals(listOf(4, 5, 3, 2, 1, 0), cards.filter { it.first == 1 }.map { it.second })
    }

    @Test
    fun `A column past the end counts as the last card`() {
        val cards = nearbyCards(listOf(3), focusedRow = 0, columnIn = { 3 })
        assertEquals(listOf(0 to 2, 0 to 1, 0 to 0), cards)
    }

    @Test
    fun `Nothing without a focused row`() {
        assertTrue(nearbyCards(emptyList(), focusedRow = -1, columnIn = { 0 }).isEmpty())
        assertTrue(nearbyCards(listOf(0, 4), focusedRow = 0, columnIn = { 0 }).isEmpty())
    }
}
