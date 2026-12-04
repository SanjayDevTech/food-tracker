package com.example.foodtracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Open Food Facts entries that carry a nutrition table but no product name are
 * common wherever coverage is thin. Rejecting them was spending a complete set
 * of nutriments on a missing title.
 */
class OffFallbackNameTest {

    @Test fun `brand and size make a usable name`() {
        assertEquals("Amul 500 g", offFallbackName("Amul", "500 g"))
    }

    @Test fun `a brand alone is enough`() {
        assertEquals("Amul", offFallbackName("Amul", null))
        assertEquals("Amul", offFallbackName("Amul", "   "))
    }

    @Test fun `a size alone is enough`() {
        assertEquals("500 g", offFallbackName(null, "500 g"))
    }

    @Test fun `nothing to build from is still a miss`() {
        assertNull(offFallbackName(null, null))
        assertNull(offFallbackName("", ""))
        assertNull(offFallbackName("  ", null))
    }
}
