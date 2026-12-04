package com.example.foodtracker.ui.screens.barcode

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeMissTest {

    @Test fun `an Indian prefix is recognised`() {
        assertTrue("8901234567890".isIndianBarcode())
        assertTrue("8906005501219".isIndianBarcode())
    }

    @Test fun `other countries are not`() {
        assertFalse("5000112637922".isIndianBarcode())   // UK
        assertFalse("0123456789012".isIndianBarcode())   // US
        assertFalse("4006381333931".isIndianBarcode())   // DE
    }

    @Test fun `no code is not an Indian code`() {
        assertFalse(null.isIndianBarcode())
        assertFalse("".isIndianBarcode())
        assertFalse("89".isIndianBarcode())
    }

    @Test fun `an Indian miss is explained as a gap, not a bad scan`() {
        val m = notFoundMessage("8901234567890")
        assertTrue(m, m.contains("gap in"))
        assertFalse(m, m.contains("came back empty"))
    }

    @Test fun `any other miss keeps the plain message`() {
        val m = notFoundMessage("5000112637922")
        assertTrue(m, m.contains("came back empty"))
        assertTrue(m, m.contains("5000112637922"))
    }
}
