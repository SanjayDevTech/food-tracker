package com.example.foodtracker.ui.components.atoms

import org.junit.Assert.assertEquals
import org.junit.Test

class FilterNumericTest {
    @Test fun commaIsTheDecimalPoint() = assertEquals("12.5", filterNumeric("12,5"))
    @Test fun onlyTheFirstSeparatorStays() = assertEquals("1.23", filterNumeric("1,2,3"))
    @Test fun mixedSeparatorsKeepTheFirst() = assertEquals("1.23", filterNumeric("1.2,3"))
    @Test fun aLonePointSurvivesMidTyping() = assertEquals(".", filterNumeric("."))
    @Test fun lettersAndSpacesGo() = assertEquals("405", filterNumeric(" 4a0 5g"))
}
