package se.gendut.klipp

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Klipp Lab: everything a video file says about itself, for the import's ⓘ - the file, the picture (codec, size, rate,
 * bit depth, colour, HDR and its brightness: HDR10's mastering and light levels, Dolby Vision's own nits per key frame),
 * the log curve Klipp found, the sound, and the device that made it.
 */
object ClipSpecs17u {
    class Section(val title: String, val rows: List<Pair<String, String>>)

    /** Blocking - on a background thread. */
    fun of(c: Context, uri: Uri): List<Section> {
        val out = ArrayList<Section>()
        val name = runCatching { se.gendut.klipp.engine.RawKind.displayName(c, uri) }.getOrNull() ?: uri.lastPathSegment.orEmpty()
        val size = runCatching {
            c.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else 0L }
        }.getOrNull() ?: 0L
        val mmr = MediaMetadataRetriever()
        val md = HashMap<Int, String>()
        runCatching {
            mmr.setDataSource(c, uri)
            for (k in intArrayOf(MediaMetadataRetriever.METADATA_KEY_DURATION, MediaMetadataRetriever.METADATA_KEY_BITRATE, MediaMetadataRetriever.METADATA_KEY_DATE,
                MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE, MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION, MediaMetadataRetriever.METADATA_KEY_LOCATION,
                MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT))
                mmr.extractMetadata(k)?.let { md[k] = it }
        }
        runCatching { mmr.release() }
        val durS = md[MediaMetadataRetriever.METADATA_KEY_DURATION]?.toLongOrNull()?.let { it / 1000.0 }
        out += Section("File", listOfNotNull(
            "Name" to name,
            if (size > 0) "Size" to mb(size) else null,
            durS?.let { "Duration" to "%.2f s".format(it) },
            md[MediaMetadataRetriever.METADATA_KEY_BITRATE]?.toLongOrNull()?.let { "Overall bit rate" to mbps(it) },
            md[MediaMetadataRetriever.METADATA_KEY_DATE]?.let { "Recorded" to date(it) },
            md[MediaMetadataRetriever.METADATA_KEY_LOCATION]?.let { "Location" to it },
        ))
        val boxes = runCatching {
            c.contentResolver.openFileDescriptor(uri, "r")?.let { pfd ->
                android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { se.gendut.klipp.engine.QtBoxes.of(it.channel) }
            }
        }.getOrNull()
        val meta = boxes?.meta.orEmpty()
        fun metaEnding(vararg ends: String) = meta.entries.firstOrNull { e -> ends.any { e.key.lowercase().endsWith(it) } }?.value?.trim()?.takeIf { it.isNotEmpty() }
        val device = listOfNotNull(metaEnding("marketname"), metaEnding("make"), metaEnding("model")).distinct()
        val software = metaEnding("software")
        if (device.isNotEmpty() || software != null) out += Section("Device", listOfNotNull(
            if (device.isNotEmpty()) "Made by" to device.joinToString(" · ") else null,
            software?.let { "Software" to it },
        ))
        val tags = runCatching { PickTags17u.of(c, uri) }.getOrNull()
        val ex = MediaExtractor()
        try {
            ex.setDataSource(c, uri, null)
            val fs = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
            fun mimeOf(f: MediaFormat) = f.getString(MediaFormat.KEY_MIME).orEmpty()
            // a Dolby Vision file shows twice to Android (the Dolby Vision track and its HEVC base layer): one Video section
            val dv = fs.firstOrNull { mimeOf(it) == MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION }
            val base = if (dv != null) fs.firstOrNull { mimeOf(it) == MediaFormat.MIMETYPE_VIDEO_HEVC } else null
            // the picture before the sound, whatever order the file keeps its tracks in
            for (f in fs.sortedBy { if (mimeOf(it).startsWith("video/")) 0 else 1 }) {
                val mime = mimeOf(f)
                if (f === base) continue
                if (mime.startsWith("video/")) out += Section("Video", video(f, mime, tags, md, durS, base))
                else if (mime.startsWith("audio/")) out += Section("Audio", audio(f, mime))
            }
        } catch (_: Exception) {
        } finally { runCatching { ex.release() } }
        val log = tags?.log
        if (log != null || tags?.insta == true || tags?.xiaomiLog == true) out += Section("Log", listOfNotNull(
            log?.let { "Curve / gamut" to it.label },
            if (tags?.insta == true && log == null) "Insta360" to "I-Log (the file names no curve)" else null,
            if (tags?.xiaomiLog == true && log == null) "Xiaomi Log" to "The file doesn't name its curve - Klipp reads it as " +
                "${se.gendut.klipp.engine.CameraLog.xiaomiInput.label} (Settings → Xiaomi LOG clips)" else null,
        ))
        if (tags?.dolby == true) se.gendut.klipp.engine.DoviNits.summary(c, uri)?.let { s ->
            out += Section("Dolby Vision brightness", listOf(
                "Brightest frame" to "${s.peak} nits",
                "Frame averages" to if (s.avgLow == s.avgHigh) "${s.avgLow} nits" else "${s.avgLow}–${s.avgHigh} nits",
                "Mastering display" to "${s.masterMax} nits",
                "Read from" to (if (s.every == 1) "all ${s.frames} frames" else "${s.frames} frames, 1 in ${s.every}") + " (L1 metadata)",
            ))
        }
        return out
    }

    /** "20261208T111552.000Z" -> "2026-12-08 11:15:52 UTC". */
    internal fun date(d: String): String = Regex("""(\d{4})(\d{2})(\d{2})T(\d{2})(\d{2})(\d{2})(?:\.\d+)?(Z?)""").matchEntire(d.trim())
        ?.destructured?.let { (y, mo, da, h, mi, se, z) -> "$y-$mo-$da $h:$mi:$se" + if (z == "Z") " UTC" else "" } ?: d

    private fun video(f: MediaFormat, mime: String, tags: PickTags17u.Tags?, md: Map<Int, String>, durS: Double?, base: MediaFormat? = null): List<Pair<String, String>> {
        val r = ArrayList<Pair<String, String>>()
        val dolby = mime == MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION
        r += "Codec" to (when (mime) {
            MediaFormat.MIMETYPE_VIDEO_HEVC -> "HEVC (H.265)"
            MediaFormat.MIMETYPE_VIDEO_AVC -> "AVC (H.264)"
            MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION -> "HEVC with Dolby Vision"
            "video/apv" -> "APV"
            MediaFormat.MIMETYPE_VIDEO_AV1 -> "AV1"
            else -> tags?.codec ?: mime.removePrefix("video/")
        })
        if (dolby && f.containsKey(MediaFormat.KEY_PROFILE)) {
            val p = DV_PROFILES[f.getInteger(MediaFormat.KEY_PROFILE)] ?: "?"
            // profile 8's compatibility follows the base layer's transfer: 8.1 HDR10 (PQ), 8.2 SDR, 8.4 HLG
            val tr = (base ?: f).int(MediaFormat.KEY_COLOR_TRANSFER)
            r += "Dolby Vision profile" to if (p != "8") p else when (tr) {
                MediaFormat.COLOR_TRANSFER_HLG -> "8.4 (HLG compatible)"; MediaFormat.COLOR_TRANSFER_ST2084 -> "8.1 (HDR10 compatible)"
                MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "8.2 (SDR compatible)"; else -> "8" }
        }
        if (base != null) r += "Base layer" to ("HEVC" + (base.int(MediaFormat.KEY_PROFILE)?.let { HEVC_PROFILES[it] }?.let { " $it" } ?: ""))
        else if (mime == MediaFormat.MIMETYPE_VIDEO_HEVC && f.containsKey(MediaFormat.KEY_PROFILE)) HEVC_PROFILES[f.getInteger(MediaFormat.KEY_PROFILE)]?.let { r += "Profile" to it }
        val w = f.int(MediaFormat.KEY_WIDTH); val h = f.int(MediaFormat.KEY_HEIGHT)
        if (w != null && h != null) r += "Size" to "$w × $h"
        md[MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION]?.takeIf { it != "0" }?.let { r += "Rotation" to "$it°" }
        val frames = md[MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT]?.toIntOrNull()
        val fps = f.num(MediaFormat.KEY_FRAME_RATE) ?: if (frames != null && durS != null && durS > 0) frames / durS else null
        fps?.let { r += "Frame rate" to "%.2f fps".format(it) }
        md[MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE]?.toDoubleOrNull()?.takeIf { it > 0 && (fps == null || kotlin.math.abs(it - fps) > 0.5) }?.let { r += "Captured at" to "%.0f fps".format(it) }
        frames?.let { r += "Frames" to "$it" }
        tags?.bits?.let { r += "Bit depth" to "$it-bit" }
        f.int(MediaFormat.KEY_BIT_RATE)?.let { r += "Bit rate" to mbps(it.toLong()) }
        f.int(MediaFormat.KEY_COLOR_STANDARD)?.let { r += "Primaries" to (when (it) { MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"; MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"
            MediaFormat.COLOR_STANDARD_BT601_PAL, MediaFormat.COLOR_STANDARD_BT601_NTSC -> "BT.601"; else -> "$it" }) }
        f.int(MediaFormat.KEY_COLOR_TRANSFER)?.let { r += "Transfer" to (when (it) { MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR (BT.709)"; MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
            MediaFormat.COLOR_TRANSFER_ST2084 -> "PQ (ST 2084)"; MediaFormat.COLOR_TRANSFER_LINEAR -> "Linear"
            else -> if (tags?.xiaomiLog == true) "Xiaomi Log (non-standard value $it)" else "Non-standard value $it" }) }
        f.int(MediaFormat.KEY_COLOR_RANGE)?.let { r += "Range" to (if (it == MediaFormat.COLOR_RANGE_FULL) "Full" else "Limited") }
        val hdr = buildList {
            if (tags?.dolby == true || dolby) add("Dolby Vision")
            tags?.hdr?.let { add(it.tag) }
        }
        if (hdr.isNotEmpty()) r += "HDR" to hdr.distinct().joinToString(" · ")
        // HDR10's static metadata (ST 2086 mastering display, CTA-861.3 light levels), where the file has it
        runCatching { f.getByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO) }.getOrNull()?.let { b ->
            b.order(java.nio.ByteOrder.LITTLE_ENDIAN)
            if (b.remaining() >= 25 && b.get(0).toInt() == 0) {
                val maxL = b.getShort(17).toInt() and 0xffff; val minL = (b.getShort(19).toInt() and 0xffff) / 10000.0
                val cll = b.getShort(21).toInt() and 0xffff; val fall = b.getShort(23).toInt() and 0xffff
                if (maxL > 0) r += "Mastering display" to "%.4f – %d nits".format(minL, maxL)
                if (cll > 0) r += "MaxCLL" to "$cll nits"
                if (fall > 0) r += "MaxFALL" to "$fall nits"
            }
        }
        return r
    }

    private fun audio(f: MediaFormat, mime: String): List<Pair<String, String>> = listOfNotNull(
        "Codec" to (when (mime) { MediaFormat.MIMETYPE_AUDIO_AAC -> "AAC"; "audio/raw" -> "PCM"; MediaFormat.MIMETYPE_AUDIO_OPUS -> "Opus"
            MediaFormat.MIMETYPE_AUDIO_AC3 -> "AC-3"; MediaFormat.MIMETYPE_AUDIO_EAC3 -> "E-AC-3"; else -> mime.removePrefix("audio/") }),
        f.int(MediaFormat.KEY_CHANNEL_COUNT)?.let { "Channels" to when (it) { 1 -> "1 (mono)"; 2 -> "2 (stereo)"; else -> "$it" } },
        f.int(MediaFormat.KEY_SAMPLE_RATE)?.let { "Sample rate" to "%.1f kHz".format(it / 1000.0) },
        f.int(MediaFormat.KEY_BIT_RATE)?.let { "Bit rate" to "${it / 1000} kb/s" },
    )

    private fun MediaFormat.int(k: String): Int? = if (containsKey(k)) runCatching { getInteger(k) }.getOrNull() else null
    private fun MediaFormat.num(k: String): Double? = if (!containsKey(k)) null else
        runCatching { getInteger(k).toDouble() }.getOrNull() ?: runCatching { getFloat(k).toDouble() }.getOrNull()
    private fun mb(b: Long) = if (b >= 1L shl 30) "%.2f GB".format(b / 1073741824.0) else "%.1f MB".format(b / 1048576.0)
    private fun mbps(bps: Long) = if (bps >= 1_000_000_000L) "%.2f Gbit/s".format(bps / 1e9) else "%.1f Mbit/s".format(bps / 1e6)

    private val DV_PROFILES = mapOf(1 to "0", 2 to "1", 4 to "2", 8 to "3", 0x10 to "4", 0x20 to "5", 0x40 to "6", 0x80 to "7", 0x100 to "8", 0x200 to "9", 0x400 to "10")
    private val HEVC_PROFILES = mapOf(1 to "Main", 2 to "Main 10", 4 to "Main Still", 4096 to "Main 10 HDR10", 8192 to "Main 10 HDR10+")
}

/** Klipp Lab: the ⓘ dialog - [uri]'s specs, read when it opens. */
@Composable
fun ClipSpecsDialog17u(uri: Uri, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val specs by produceState<List<ClipSpecs17u.Section>?>(null, uri) { value = withContext(Dispatchers.IO) { ClipSpecs17u.of(ctx, uri) } }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = K.SurfaceHigh,
        title = { Text("Clip details", color = K.OnSurface) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).testTag("clipSpecs")) {
                val s = specs
                if (s == null) Text("Reading the file…", color = K.OnSurfaceVar, fontSize = 13.sp)
                else for (sec in s) {
                    Text(sec.title, color = K.Primary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    for ((k, v) in sec.rows) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(k, color = K.OnSurfaceVar, fontSize = 12.sp, modifier = Modifier.width(120.dp))
                        Text(v, color = K.OnSurface, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = { FlatTextButton(onClose, Modifier.testTag("clipSpecs:close")) { Text("Close") } },
    )
}
