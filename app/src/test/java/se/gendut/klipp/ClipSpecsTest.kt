package se.gendut.klipp

import org.junit.Assert.assertEquals
import org.junit.Test

/** Klipp Lab: the ⓘ dialog's date, as the 17 Ultra writes it. */
class ClipSpecsTest {
    @Test fun date() {
        assertEquals("2026-12-08 11:15:52 UTC", ClipSpecs17u.date("20261208T111552.000Z"))
        assertEquals("2026-12-08 11:15:52", ClipSpecs17u.date("20261208T111552"))
        assertEquals("something else", ClipSpecs17u.date("something else"))
    }
}
