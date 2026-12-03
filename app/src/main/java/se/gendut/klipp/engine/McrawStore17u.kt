package se.gendut.klipp.engine

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/**
 * Klipp Lab: the developed MotionCam RAW clips. A .mcraw is developed once, at import, into the app's own storage
 * (filesDir/mcraw, never the gallery) and the timeline uses that file; the .mcraw stays the source. The same file at the
 * same settings reuses its develop. index.json keeps what each develop was made from (source and EI), for the RAW
 * settings to come. A develop no project uses any more (the project or the clip deleted) is removed by [clean].
 */
object McrawStore17u {
    fun dir(c: Context) = File(c.filesDir, "mcraw").apply { mkdirs() }

    /** Bumped when develops are made or removed, so the storage figures in Settings follow. */
    var revision by androidx.compose.runtime.mutableIntStateOf(0)
    private fun index(c: Context) = File(dir(c), "index.json")

    private val DEFAULT_OUT = OpenDrt.Input.SLOG3.key

    /**
     * The develop of [src] (named [name]) at [ei] into [out] (an [OpenDrt.Input] key): the same source at the same
     * settings is the same file.
     */
    fun fileFor(c: Context, src: Uri, name: String, ei: Int, out: String = DEFAULT_OUT, wb: String = "", draft: Boolean = false): File {
        val base = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_.-]"), "_").take(60)
        val key = src.toString() + "|ei" + ei + (if (out != DEFAULT_OUT) "|$out" else "") + (if (wb.isNotEmpty()) "|wb$wb" else "") + (if (draft) "|draft" else "")
        val h = key.hashCode().toUInt().toString(16)
        return File(dir(c), "${base}_ei${ei}${if (out != DEFAULT_OUT) "_$out" else ""}${if (wb.isNotEmpty()) "_wb" else ""}${if (draft) DRAFT else ""}_$h.mp4")
    }

    /** Klipp Lab: a quick develop's file name mark (half size, see [develop]'s draft). */
    private const val DRAFT = "_draft"

    /** A quick (half size) develop, still waiting for its full one ([finishDrafts]). */
    fun isDraft(c: Context, uri: Uri?): Boolean {
        if (uri == null || uri.scheme != "file") return false
        val f = File(uri.path ?: return false)
        return f.parentFile?.absolutePath == dir(c).absolutePath && f.name.contains(DRAFT + "_")
    }

    /** The white balance settings as a key (empty = as shot). */
    private fun wbKey(camWb: FloatArray?, live: Pair<String, FloatArray>?): String {
        fun f(a: FloatArray?) = a?.takeIf { v -> v.any { kotlin.math.abs(it - 1f) > 1e-4f } }?.joinToString(",") { "%.4f".format(java.util.Locale.ROOT, it) }
        return listOfNotNull(f(camWb), live?.let { l -> f(l.second)?.let { "${l.first}:$it" } }).joinToString("|")
    }

    /** Develops [src] (or reuses its develop). Blocking: call off the main thread. */
    /** [ei0] ≤ 0: Auto ([McrawConvert.autoEi], 800 when the file can't be measured). */
    /** [camWb], [liveWb]: white balance (see McrawConvert.convert). */
    /** [draft]: half size, no demosaic – quick, for editing; [finishDrafts] makes the full one in the background. */
    /** [auto]: the EI was picked by Auto (kept when a draft's EI is used again for its full develop). */
    fun develop(c: Context, src: Uri, name: String, ei0: Int, out: String = DEFAULT_OUT,
                camWb: FloatArray? = null, liveWb: Pair<String, FloatArray>? = null, draft: Boolean = false,
                auto: Boolean = ei0 <= 0, progress: (Float) -> Unit): McrawConvert.Result {
        val ei = if (ei0 <= 0) McrawConvert.autoEi(c, src) ?: 800 else ei0
        val f = fileFor(c, src, name, ei, out, wbKey(camWb, liveWb), draft)
        if (f.exists() && f.length() > 0) {
            if (infoOfFile(c, f) == null) record(c, f, src, name, ei, out, auto, camWb)
            return McrawConvert.Result(Uri.fromFile(f), "Reused ${f.name}", "")
        }
        val r = McrawConvert.convert(c, src, draft = draft, outFile = f, ei = ei, out = out, camWb = camWb, liveWb = liveWb, progress = progress)
        if (r.uri != null) { record(c, f, src, name, ei, out, auto, r.camWb); revision++ }
        return r
    }

    @Synchronized private fun record(c: Context, f: File, src: Uri, name: String, ei: Int, out: String, auto: Boolean, camWb: FloatArray?) {
        val o = runCatching { JSONObject(index(c).readText()) }.getOrDefault(JSONObject())
        val e = JSONObject().put("source", src.toString()).put("name", name).put("ei", ei).put("auto", auto).put("out", out).put("made", System.currentTimeMillis())
        camWb?.takeIf { v -> v.any { kotlin.math.abs(it - 1f) > 1e-4f } }?.let { e.put("wb", org.json.JSONArray(it.map { x -> x.toDouble() })) }
        o.put(f.name, e)
        runCatching { index(c).writeText(o.toString()) }
    }

    /** What a develop was made from. */
    data class Info(val source: Uri, val name: String, val ei: Int, val out: String, val auto: Boolean = false,
                    /** Camera white balance over as shot baked into the develop (null = as shot). */
                    val camWb: List<Float>? = null)

    /** The develop behind [uri] (a clip's file), or null when it is not one. Reads a small file: off the main thread. */
    fun infoOf(c: Context, uri: Uri?): Info? {
        if (uri == null || uri.scheme != "file") return null
        val f = File(uri.path ?: return null)
        if (f.parentFile?.absolutePath != dir(c).absolutePath) return null
        return infoOfFile(c, f)
    }

    private fun infoOfFile(c: Context, f: File): Info? {
        val o = runCatching { JSONObject(index(c).readText()).optJSONObject(f.name) }.getOrNull() ?: return null
        val src = o.optString("source").takeIf { it.isNotEmpty() } ?: return null
        val wb = o.optJSONArray("wb")?.takeIf { it.length() == 3 }?.let { a -> List(3) { a.getDouble(it).toFloat() } }
        return Info(Uri.parse(src), o.optString("name", f.name), o.optInt("ei", 800), o.optString("out", DEFAULT_OUT), o.optBoolean("auto", false), wb)
    }

    /**
     * Links every media item of the open project that uses [old] to [new] (set by the open project). The develop
     * left behind is removed by [clean] once no project uses it.
     */
    @Volatile var relink: ((old: Uri, new: Uri) -> Unit)? = null
    /** Klipp Lab: whether the open project has a media item on this file (a placeholder handed over, see Placeholder17u). Main thread. */
    @Volatile var has: ((Uri) -> Boolean)? = null
    /** Klipp Lab: takes this file's media out of the open project, with its clips (a placeholder whose develop failed). */
    @Volatile var remove: ((Uri) -> Unit)? = null
    /** Klipp Lab: develops what the open project still has as quick develops or placeholders (set by the open project). */
    @Volatile var kick: (() -> Unit)? = null

    /**
     * Klipp Lab (as in Klipp 0.22, Flabbjaxaren, 22134e9): a placeholder for [src]'s develop at [ei] (≤ 0: Auto) into
     * [out], noted like a develop – one left behind (the app closed while it was developing, or its develop failed) is
     * developed when its project is opened again or the import is done.
     */
    fun notePlaceholder(c: Context, placeholder: Uri, src: Uri, name: String, ei: Int, out: String) {
        val f = File(placeholder.path ?: return)
        if (f.parentFile?.absolutePath != dir(c).absolutePath) return
        record(c, f, src, name, ei, out, ei <= 0, null)
    }

    /** How many times a placeholder left behind was developed in this run (two at most: a file that can't be developed isn't tried for good). */
    private val tries = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** The develop running in the background for the RAW settings: "name: 42 %", null = none. */
    var working by androidx.compose.runtime.mutableStateOf<String?>(null)
    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    /**
     * Develops [info]'s source again at [ei] into [out] in the background and, when done, puts it in the place of
     * [old] in the project; [done] (on the main thread) gets the new file, or null and the reason.
     */
    fun redevelop(c: Context, old: Uri, info: Info, ei: Int, out: String, liveWb: Pair<String, FloatArray>? = null, done: (Uri?, String) -> Unit) {
        if (working != null) return
        val app = c.applicationContext
        working = "${info.name}: 0 %"
        bg.launch {
            val r = runCatching { develop(app, info.source, info.name, ei, out, info.camWb?.toFloatArray(), liveWb) { p -> working = "${info.name}: ${(p * 100).toInt()} %" } }
                .getOrElse { McrawConvert.Result(null, it.message ?: it.toString(), "") }
            runCatching { File(app.getExternalFilesDir(null), "mcraw_convert.txt").writeText(r.summary + "\n" + r.log) }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                working = null
                if (r.uri != null && r.uri != old) relink?.invoke(old, r.uri)
                done(r.uri, r.summary)
            }
        }
    }

    private val manyLock = kotlinx.coroutines.sync.Mutex()
    /** Klipp Lab: a develop running or waiting (a redevelop, a queue of them, quick develops' full ones): Render waits. */
    val busy: Boolean get() = working != null || drafts > 0 || manyLock.isLocked

    /**
     * Klipp Lab: several clips developed again at [ei] into [out], one after another (a grade pasted with its develop):
     * each put in its old develop's place when done ([relink]), then [done] on the main thread.
     */
    fun redevelopMany(c: Context, jobs: List<Pair<Uri, Info>>, ei: Int, out: String, done: (old: Uri, new: Uri?) -> Unit) {
        if (jobs.isEmpty()) return
        val app = c.applicationContext
        bg.launch {
            manyLock.withLock {
                for ((k, j) in jobs.withIndex()) {
                    val (old, info) = j
                    val left = jobs.size - k
                    working = "${info.name}: 0 % ($left left)"
                    val r = runCatching { develop(app, info.source, info.name, ei, out, info.camWb?.toFloatArray()) { p -> working = "${info.name}: ${(p * 100).toInt()} % ($left left)" } }
                        .getOrElse { McrawConvert.Result(null, it.message ?: it.toString(), "") }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (r.uri != null && r.uri != old) relink?.invoke(old, r.uri)
                        done(old, r.uri)
                    }
                }
                working = null
            }
        }
    }

    /** An import is developing its .mcraw files ([finishDrafts] waits for it). */
    @Volatile var importing = false

    /** Drafts waiting for (or making) their full develop. */
    var drafts by androidx.compose.runtime.mutableIntStateOf(0)
    private val queued = java.util.Collections.synchronizedSet(HashSet<String>())
    private val fullLock = kotlinx.coroutines.sync.Mutex()

    /**
     * Klipp Lab: the quick develops among [uris] (the open project's files) get their full develop in the background,
     * one at a time, each put in the draft's place when done ([relink]). Called whenever the project changes, so a
     * project opened again finishes what was left (a full develop already made is reused at once).
     */
    fun finishDrafts(c: Context, uris: Collection<Uri>) {
        val app = c.applicationContext
        for (u in uris) {
            // Klipp Lab: also a placeholder no import is developing any more (Klipp 0.22, Flabbjaxaren, 60ef1b9)
            val left = Placeholder17u.isPlaceholder(u) && !importing && (tries[u.toString()] ?: 0) < 2
            if (!(isDraft(app, u) || left) || !queued.add(u.toString())) continue
            if (left) tries[u.toString()] = (tries[u.toString()] ?: 0) + 1
            if (drafts++ == 0) Proxies.hold(true)
            bg.launch {
                // a moment first: the import that brought the draft in is still adding it to the project
                kotlinx.coroutines.delay(1500)
                fullLock.withLock {
                    val info = infoOf(app, u)
                    val r = if (info == null) null else {
                        // after an import still developing (both at once would slow each other) and a Develop from the RAW settings
                        while (importing || working != null) kotlinx.coroutines.delay(500)
                        working = "${info.name} (full size): 0 %"
                        runCatching {
                            develop(app, info.source, info.name, info.ei, info.out, info.camWb?.toFloatArray(), auto = info.auto) { p ->
                                working = "${info.name} (full size): ${(p * 100).toInt()} %"
                            }
                        }.getOrNull()
                    }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (info != null) working = null
                        drafts = (drafts - 1).coerceAtLeast(0)
                        queued.remove(u.toString())
                        // the full develop takes the draft's place first, then the proxies go on (none for the draft)
                        if (r?.uri != null) relink?.invoke(u, r.uri)
                        if (drafts == 0 && !importing) Proxies.hold(false)
                    }
                }
            }
        }
    }

    /** Deletes every develop (Settings → Clear). */
    fun clearAll(c: Context) { dir(c).listFiles()?.forEach { it.delete() }; revision++ }

    fun bytes(c: Context): Long = dir(c).listFiles()?.filter { it.isFile && it.name.endsWith(".mp4") }?.sumOf { it.length() } ?: 0L

    /**
     * Removes the develops that no project (nor a project's saved versions) mentions any more, and leftovers of
     * develops that were stopped. [projects]: the projects' folder.
     */
    @Synchronized fun clean(c: Context, projects: File) {
        val files = dir(c).listFiles()?.filter { it.isFile } ?: return
        if (files.isEmpty()) return
        val texts = projects.walkTopDown().filter { it.isFile && (it.name.endsWith(".json") || it.name.endsWith(".fcproj") || it.name.endsWith(".bak")) }
            .mapNotNull { runCatching { it.readText() }.getOrNull() }.toList()
        val o = runCatching { JSONObject(index(c).readText()) }.getOrDefault(JSONObject())
        var changed = false
        for (f in files) {
            if (f.name == "index.json") continue
            val stale = f.name.endsWith(".part") && System.currentTimeMillis() - f.lastModified() > 60 * 60 * 1000L
            // (a placeholder just made may not be in a saved project yet: it is left a while)
            val young = f.name.contains(Placeholder17u.MARK) && System.currentTimeMillis() - f.lastModified() < 30 * 60 * 1000L
            val unused = f.name.endsWith(".mp4") && !young && texts.none { it.contains(f.name) }
            if (stale || unused) {
                f.delete()
                if (o.has(f.name)) { o.remove(f.name); changed = true }
            }
        }
        if (changed) { runCatching { index(c).writeText(o.toString()) }; revision++ }
    }
}
