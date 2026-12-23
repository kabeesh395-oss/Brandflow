package com.example

import com.example.brandflow.ui.screens.isValidIsoCalendarDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandFlowCalendarDateUnitTest {
    @Test
    fun validatesCalendarDatesNotJustTheirFormat() {
        assertTrue("2028-02-29".isValidIsoCalendarDate())
        assertFalse("2026-02-29".isValidIsoCalendarDate())
        assertFalse("2026-04-31".isValidIsoCalendarDate())
        assertFalse("2026-4-03".isValidIsoCalendarDate())
    }
}
