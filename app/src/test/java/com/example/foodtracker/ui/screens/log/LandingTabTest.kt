package com.example.foodtracker.ui.screens.log

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which tab the food picker opens on.
 *
 * Worth a test for three branches because of when they fire: once, on the
 * first frame of the screen users hit more than any other, against state the
 * developer's own phone never has — a fresh install has no logs and no
 * favourites, and a phone that has been used for a month has both.
 */
class LandingTabTest {

    /** Anything logged at all beats everything else. */
    @Test
    fun `one logged food is enough to land on Recent`() {
        assertEquals(LogTab.Recent, landingTab(recentCount = 1, favouriteCount = 0))
        assertEquals(LogTab.Recent, landingTab(recentCount = 1, favouriteCount = 50))
        assertEquals(LogTab.Recent, landingTab(recentCount = 30, favouriteCount = 0))
    }

    /**
     * Favourites only once there are enough to be worth a screen. Four is a
     * near-empty grid you then have to leave; five is a list.
     */
    @Test
    fun `favourites need to be worth landing on`() {
        assertEquals(LogTab.All, landingTab(recentCount = 0, favouriteCount = 4))
        assertEquals(LogTab.Favourites, landingTab(recentCount = 0, favouriteCount = 5))
        assertEquals(LogTab.Favourites, landingTab(recentCount = 0, favouriteCount = 6))
    }

    /**
     * A fresh install lands on All, which is the one case where the screen
     * also focuses the search field — there is nothing else to offer.
     */
    @Test
    fun `a fresh install lands on All`() {
        assertEquals(LogTab.All, landingTab(recentCount = 0, favouriteCount = 0))
    }
}
