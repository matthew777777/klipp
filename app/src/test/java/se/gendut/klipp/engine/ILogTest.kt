package se.gendut.klipp.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/** Klipp Lab: Insta360 I-Log against the table in Insta360's I-Log White Paper (June 2026). */
class ILogTest {
    private fun lin(code: Float) = OpenDrt.oetf(code, OpenDrt.Input.ILOG.oetf)

    @Test fun theWhitePapersPointsAreMet() {
        assertEquals(0f, lin(0.0905593f), 1e-5f)
        assertEquals(0.18f, lin(0.422003f), 1e-4f)
        assertEquals(22f, lin(1.0f), 0.01f)
    }

    @Test fun theToeMeetsTheLog() {
        val t = 0.154402f
        assertEquals(lin(t - 1e-5f), lin(t + 1e-5f), 1e-4f)
        assertEquals(0.01104854f, lin(t), 1e-4f)
    }

    @Test fun itIsAnInputWithBt2020() {
        assertEquals(OpenDrt.Input.ILOG, OpenDrt.Input.of("ilog"))
        assertEquals("Insta360 I-Log", OpenDrt.Input.ILOG.label)
    }
}
