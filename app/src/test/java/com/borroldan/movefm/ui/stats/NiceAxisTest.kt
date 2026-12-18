package com.borroldan.movefm.ui.stats

import org.junit.Assert.assertEquals
import org.junit.Test

class NiceAxisTest {
    @Test
    fun theAxisEndsOnAWholeStepAboveTheTallestBar() {
        assertEquals(1.0 to 1.0, niceAxis(0.0))
        assertEquals(1.0 to 4.0, niceAxis(4.0))
        assertEquals(5.0 to 20.0, niceAxis(17.0))
        assertEquals(5.0 to 25.0, niceAxis(21.0))
        assertEquals(50.0 to 250.0, niceAxis(230.0))
    }
}
