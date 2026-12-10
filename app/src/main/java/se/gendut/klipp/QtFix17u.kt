package se.gendut.klipp

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap

/**
 * Klipp Lab: QuickTime files Android can't open because of their metadata.
 *
 * Blackmagic Camera (2.1, on an iPhone) writes text fields with no text at all (project, title, director, camera
 * operator) in the movie's metadata ('meta' → 'keys'/'ilst' in 'moov'). Android's own MP4 reader gives up on the whole
 * file at such a field: no duration, no picture, no sound - for Klipp, for the gallery's details, for MediaStore. Found by
 * taking the file apart one box at a time: with just those empty fields left out it opens, Dolby Vision included.
 *
 * Nothing is copied or changed on the phone: a clip like that is opened through [QtFixProvider], which reads the original
 * file and serves it with its metadata box rebuilt without the empty fields (the same length, the rest padded with a
 * 'free' box), so every reader in the app (extractor, retriever, decoder, player) sees a file Android can open.
 */
object QtFix17u {
    /** The rebuilt metadata box: where it starts in the file and its new bytes (the same length as the original). */
    class Patch(val at: Long, val bytes: ByteArray)

    private val NONE = Patch(-1, ByteArray(0))
    private val patches = ConcurrentHashMap<String, Patch>()

    private fun authority(c: Context) = "${c.packageName}.qtfix"

    /** [uri] as the app should open it: through [QtFixProvider] when Android can't open the file itself, else as it is. Blocking. */
    fun wrap(c: Context, uri: Uri): Uri {
        if (uri.authority == authority(c)) return uri
        val name = runCatching { se.gendut.klipp.engine.RawKind.displayName(c, uri) }.getOrNull().orEmpty().lowercase()
        if (!(name.endsWith(".mov") || name.endsWith(".mp4") || name.endsWith(".m4v") || name.isEmpty())) return uri
        if (patchFor(c, uri) == null) return uri
        return Uri.Builder().scheme("content").authority(authority(c)).appendPath("f").appendPath(uri.toString()).build()
            .also { CrashReport.note("QuickTime metadata Android can't read in $name: opened without its empty fields") }
    }

    /** The original file behind a [QtFixProvider] uri. */
    fun sourceOf(uri: Uri): Uri? = uri.pathSegments.getOrNull(1)?.let(Uri::parse)

    fun patchFor(c: Context, uri: Uri): Patch? {
        val key = uri.toString()
        patches[key]?.let { return it.takeIf { p -> p !== NONE } }
        val p = runCatching {
            c.contentResolver.openFileDescriptor(uri, "r")?.use { pfd -> FileInputStream(pfd.fileDescriptor).channel.use { scan(it) } }
        }.getOrNull()
        patches[key] = p ?: NONE
        return p
    }

    /** The movie box's metadata, rebuilt without empty text fields - null when it has none (the file is left as it is). */
    internal fun scan(ch: FileChannel): Patch? {
        val size = ch.size()
        var pos = 0L
        while (pos + 8 <= size) {
            val h = read(ch, pos, 16) ?: return null
            var len = (h.getInt(0).toLong() and 0xffffffffL)
            val type = String(ByteArray(4) { h.get(4 + it) }, Charsets.ISO_8859_1)
            var head = 8
            if (len == 1L) { len = h.getLong(8); head = 16 } else if (len == 0L) len = size - pos
            if (len < head) return null
            if (type == "moov") {
                if (len > 64L shl 20) return null
                val moov = read(ch, pos, len.toInt()) ?: return null
                return inMoov(moov.array(), head, pos)
            }
            pos += len
        }
        return null
    }

    private fun inMoov(b: ByteArray, start: Int, base: Long): Patch? {
        var p = start
        while (p + 8 <= b.size) {
            val len = u32(b, p); if (len < 8 || p + len > b.size) return null
            if (tag(b, p + 4) == "meta") return rebuildMeta(b.copyOfRange(p, p + len))?.let { Patch(base + p, it) }
            p += len
        }
        return null
    }

    /** [meta] with the 'ilst' entries whose value is empty left out, padded back to its length; null if there are none. */
    internal fun rebuildMeta(meta: ByteArray): ByteArray? {
        // QuickTime's 'meta' holds its boxes directly; the ISO one starts with a version and flags
        var p = if (tag(meta, 12) == "hdlr") 8 else 12
        val out = java.io.ByteArrayOutputStream()
        out.write(meta, 8, p - 8)
        var dropped = 0
        while (p + 8 <= meta.size) {
            val len = u32(meta, p); if (len < 8 || p + len > meta.size) return null
            if (tag(meta, p + 4) == "ilst") {
                val kept = java.io.ByteArrayOutputStream()
                var q = p + 8
                while (q + 8 <= p + len) {
                    val el = u32(meta, q); if (el < 8 || q + el > p + len) return null
                    // an entry's value: its 'data' box (size, 'data', type, locale, then the value) - 16 bytes is no value
                    val empty = el >= 16 && tag(meta, q + 12) == "data" && u32(meta, q + 8) <= 16
                    if (empty) dropped++ else kept.write(meta, q, el)
                    q += el
                }
                val k = kept.toByteArray()
                out.write(be(8 + k.size)); out.write("ilst".toByteArray()); out.write(k)
            } else out.write(meta, p, len)
            p += len
        }
        if (dropped == 0) return null
        val body = out.toByteArray()
        val pad = meta.size - 8 - body.size
        if (pad < 8) return null
        return ByteBuffer.allocate(meta.size).put(be(8 + body.size)).put("meta".toByteArray()).put(body)
            .put(be(pad)).put("free".toByteArray()).array()
    }

    /**
     * The sample-entry codes (fourcc) of the file's sound tracks that hold samples, in file order - the engine's audio
     * streams. Blocking; empty when the file isn't MP4/QuickTime or can't be read.
     */
    fun audioCodes(c: Context, uri: Uri): List<String> = runCatching {
        c.contentResolver.openFileDescriptor(uri, "r")?.use { pfd -> FileInputStream(pfd.fileDescriptor).channel.use { audioCodes(it) } }
    }.getOrNull().orEmpty()

    internal fun audioCodes(ch: FileChannel): List<String> {
        val size = ch.size()
        var pos = 0L
        while (pos + 8 <= size) {
            val h = read(ch, pos, 16) ?: return emptyList()
            var len = h.getInt(0).toLong() and 0xffffffffL
            val type = String(ByteArray(4) { h.get(4 + it) }, Charsets.ISO_8859_1)
            var head = 8
            if (len == 1L) { len = h.getLong(8); head = 16 } else if (len == 0L) len = size - pos
            if (len < head) return emptyList()
            if (type == "moov") {
                if (len > 64L shl 20) return emptyList()
                val b = read(ch, pos, len.toInt())?.array() ?: return emptyList()
                return children(b, head, b.size).filter { it.second == "trak" }.mapNotNull { (at, _, l) -> soundCode(b, at, at + l) }
            }
            pos += len
        }
        return emptyList()
    }

    /** (offset, type, length) of the boxes in b[from, to). */
    private fun children(b: ByteArray, from: Int, to: Int): List<Triple<Int, String, Int>> {
        val out = ArrayList<Triple<Int, String, Int>>()
        var p = from
        while (p + 8 <= to) {
            val l = u32(b, p); if (l < 8 || p + l > to) break
            out += Triple(p, tag(b, p + 4), l); p += l
        }
        return out
    }

    private fun child(b: ByteArray, at: Int, end: Int, type: String) = children(b, at + 8, end).firstOrNull { it.second == type }

    /** A 'trak''s sample-entry code if it is a sound track with samples, else null. */
    private fun soundCode(b: ByteArray, at: Int, end: Int): String? {
        val mdia = child(b, at, end, "mdia") ?: return null
        val hdlr = child(b, mdia.first, mdia.first + mdia.third, "hdlr") ?: return null
        if (tag(b, hdlr.first + 16) != "soun") return null
        val minf = child(b, mdia.first, mdia.first + mdia.third, "minf") ?: return null
        val stbl = child(b, minf.first, minf.first + minf.third, "stbl") ?: return null
        val stsd = child(b, stbl.first, stbl.first + stbl.third, "stsd") ?: return null
        val stsz = child(b, stbl.first, stbl.first + stbl.third, "stsz")
        // (a track with no samples isn't a stream: stsz's count, after its version, flags and fixed size)
        if (stsz != null && stsz.third >= 20 && u32(b, stsz.first + 16) == 0) return null
        if (u32(b, stsd.first + 12) < 1 || stsd.first + 24 > b.size) return null
        return tag(b, stsd.first + 20)
    }

    /** Sound codes Android has no decoder for: Apple's positional (spatial) audio, an iPhone 16's second sound track. */
    val UNDECODABLE = setOf("apac")

    private fun read(ch: FileChannel, at: Long, n: Int): ByteBuffer? {
        val bb = ByteBuffer.allocate(n).order(ByteOrder.BIG_ENDIAN)
        var got = 0
        while (got < n) { val r = ch.read(bb, at + got); if (r <= 0) break; got += r }
        return if (got >= minOf(n, 8)) bb.also { it.rewind() } else null
    }

    private fun u32(b: ByteArray, p: Int) = ((b[p].toInt() and 0xff) shl 24) or ((b[p + 1].toInt() and 0xff) shl 16) or
        ((b[p + 2].toInt() and 0xff) shl 8) or (b[p + 3].toInt() and 0xff)
    private fun tag(b: ByteArray, p: Int) = if (p + 4 <= b.size) String(b, p, 4, Charsets.ISO_8859_1) else ""
    private fun be(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
}

/** Klipp Lab: serves a [QtFix17u] clip - the original file, read as it is, with its metadata box rebuilt. */
class QtFixProvider : ContentProvider() {
    private val io by lazy { Handler(HandlerThread("qtfix").also { it.start() }.looper) }

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val c = context ?: throw FileNotFoundException()
        val src = QtFix17u.sourceOf(uri) ?: throw FileNotFoundException(uri.toString())
        val pfd = c.contentResolver.openFileDescriptor(src, "r") ?: throw FileNotFoundException(src.toString())
        val ch = FileInputStream(pfd.fileDescriptor).channel
        val size = pfd.statSize
        val patch = QtFix17u.patchFor(c, src)
        val sm = c.getSystemService(StorageManager::class.java)
        return sm.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
            override fun onGetSize() = size
            override fun onRead(offset: Long, n: Int, data: ByteArray): Int {
                val bb = ByteBuffer.wrap(data, 0, n)
                var got = 0
                while (got < n) { val r = ch.read(bb, offset + got); if (r <= 0) break; got += r }
                // where the read meets the rebuilt metadata box, its new bytes
                if (patch != null) {
                    val from = maxOf(offset, patch.at); val to = minOf(offset + got, patch.at + patch.bytes.size)
                    if (from < to) System.arraycopy(patch.bytes, (from - patch.at).toInt(), data, (from - offset).toInt(), (to - from).toInt())
                }
                return got
            }
            override fun onRelease() { runCatching { ch.close() }; runCatching { pfd.close() } }
        }, io)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
        val c = context ?: return null
        val src = QtFix17u.sourceOf(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val name = runCatching { se.gendut.klipp.engine.RawKind.displayName(c, src) }.getOrNull()
        val size = runCatching { c.contentResolver.openFileDescriptor(src, "r")?.use { it.statSize } }.getOrNull()
        return MatrixCursor(cols).apply {
            addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> name; OpenableColumns.SIZE -> size; else -> null } })
        }
    }

    override fun getType(uri: Uri): String {
        val n = uri.lastPathSegment.orEmpty().lowercase()
        return if (n.endsWith(".mov")) "video/quicktime" else "video/mp4"
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
