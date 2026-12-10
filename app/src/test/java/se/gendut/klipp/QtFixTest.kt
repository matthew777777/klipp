package se.gendut.klipp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/** Klipp Lab: Blackmagic Camera's empty metadata fields left out of a QuickTime file's 'meta', its length kept. */
class QtFixTest {
    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
        return ByteArrayOutputStream().apply { write(be(8 + body.size)); write(type.toByteArray()); write(body) }.toByteArray()
    }
    private fun be(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun entry(index: Int, value: String) = ByteArrayOutputStream().apply {
        val data = box("data", be(1), be(0), value.toByteArray())
        write(be(8 + data.size)); write(be(index)); write(data)
    }.toByteArray()
    private fun meta(vararg entries: ByteArray) = box("meta",
        box("hdlr", ByteArray(4), ByteArray(4), "mdta".toByteArray(), ByteArray(12), byteArrayOf(0)),
        box("keys", ByteArray(4), be(0)),
        box("ilst", *entries))

    @Test fun emptyFieldsLeftOut() {
        val m = meta(entry(1, "Apple Inc."), entry(2, ""), entry(3, "Blackmagic Cam"), entry(4, ""))
        val out = QtFix17u.rebuildMeta(m)
        assertNotNull(out)
        assertEquals(m.size, out!!.size)
        // the same box with only the two filled fields, then 'free' padding to the old length
        val want = meta(entry(1, "Apple Inc."), entry(3, "Blackmagic Cam"))
        assertArrayEquals(want, out.copyOfRange(0, want.size))
        assertEquals("free", String(out, want.size + 4, 4))
    }

    @Test fun nothingEmptyNothingChanged() {
        assertNull(QtFix17u.rebuildMeta(meta(entry(1, "Apple Inc."), entry(3, "Blackmagic Cam"))))
    }

    @Test fun scanFindsTheMovieMeta() {
        val mdat = box("mdat", ByteArray(100))
        val m = meta(entry(1, "x"), entry(2, ""))
        val moov = box("moov", box("mvhd", ByteArray(100)), m)
        val f = File.createTempFile("qtfix", ".mov")
        try {
            f.writeBytes(box("ftyp", "qt  ".toByteArray(), ByteArray(4)) + mdat + moov)
            val p = RandomAccessFile(f, "r").use { QtFix17u.scan(it.channel) }
            assertNotNull(p)
            val metaAt = f.length() - m.size
            assertEquals(metaAt, p!!.at)
            assertEquals(m.size, p.bytes.size)
        } finally { f.delete() }
    }

    private fun trak(handler: String, code: String, samples: Int) = box("trak", box("mdia",
        box("hdlr", ByteArray(4), "mhlr".toByteArray(), handler.toByteArray(), ByteArray(12)),
        box("minf", box("stbl",
            box("stsd", ByteArray(4), be(1), box(code, ByteArray(28))),
            box("stsz", ByteArray(4), be(0), be(samples))))))

    @Test fun soundTracksInFileOrder() {
        // an iPhone 16 clip: picture, stereo AAC, spatial APAC, metadata; a sound track with no samples isn't a stream
        val moov = box("moov", box("mvhd", ByteArray(100)), trak("vide", "hvc1", 10), trak("soun", "mp4a", 10),
            trak("soun", "apac", 10), trak("meta", "mebx", 10), trak("soun", "lpcm", 0))
        val f = File.createTempFile("qtaudio", ".mov")
        try {
            f.writeBytes(box("ftyp", "qt  ".toByteArray(), ByteArray(4)) + box("mdat", ByteArray(64)) + moov)
            val codes = RandomAccessFile(f, "r").use { QtFix17u.audioCodes(it.channel) }
            assertEquals(listOf("mp4a", "apac"), codes)
            assertEquals(listOf(1), codes.indices.filter { codes[it] in QtFix17u.UNDECODABLE })
        } finally { f.delete() }
    }
}
