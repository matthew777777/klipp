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

    // (the bytes after the model in an X6 clip's trailer, v1.3.598: I-Log and the standard profile)
    private fun hex(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun tail(trailer: String, end: Boolean = true) =
        ByteArray(300) { 0x7e } + hex(trailer) + ByteArray(1400) { 3 } + if (end) "8db42d694ccc418790edff439fe026bf".toByteArray() else ByteArray(0)
    private val iLog = "496e7374613336302058361a0776312e332e353938ef918aeed6cd0448c0fa974a500e9001019a010608801e10f010a0011eb20105495f4c6f67c001bdb8c7c001c90185eb51b81e853340d201350818"
    private val standard = "496e7374613336302058361a0776312e332e353938a8918aeed6cd0448c4a69a1150039001019a010608801e10f010a0011eb201087374616e64617264c001bec5edb101c90185eb51b81e853340d201"

    @Test fun anX6ClipInILogIsFound() = assertEquals(OpenDrt.Input.ILOG, CameraLog.insta(tail(iLog)))
    @Test fun theStandardProfileIsNot() = assertEquals(null, CameraLog.insta(tail(standard)))
    @Test fun noTrailerEndNothing() = assertEquals(null, CameraLog.insta(tail(iLog, end = false)))
    @Test fun anEmptyTailNothing() = assertEquals(null, CameraLog.insta(ByteArray(0)))
    @Test fun theCamerasOwnFileHasTheTrailer() {
        assertEquals(true, CameraLog.instaTrailer(tail(standard)))
        assertEquals(false, CameraLog.instaTrailer(tail(standard, end = false)))
    }

    // Klipp Lab: Mi-Log - colour-science's log_decoding_MiLog(0.45345968) = 0.18; GP-Log2 - GoPro's 18 % at code 0.542
    @Test fun miLogGrey() = assertEquals(0.18, OpenDrt.oetf(0.45345968f, OpenDrt.Input.MILOG.oetf).toDouble(), 0.001)
    @Test fun gpLog2Grey() = assertEquals(0.18, OpenDrt.oetf(0.5416f, OpenDrt.Input.GPLOG2.oetf).toDouble(), 0.002)
    @Test fun gpLog2Black() = assertEquals(0.0, OpenDrt.oetf(0f, OpenDrt.Input.GPLOG2.oetf).toDouble(), 1e-6)

    // Klipp Lab: a GoPro MISSION 1 Pro's GPMF colour setting, as in its files ("GPLOG2\0IC", "FLAT\0ATIC")
    private fun ptcl(v: String) = byteArrayOf(1, 2) + "PTCL".toByteArray() + byteArrayOf('c'.code.toByte(), 1, 0, 10) + v.toByteArray()
    @Test fun goproLog2() = assertEquals(OpenDrt.Input.GPLOG2, CameraLog.gopro(ptcl("GPLOG2\u0000IC")))
    @Test fun goproFlat() = assertEquals(null, CameraLog.gopro(ptcl("FLAT\u0000ATIC")))
}
