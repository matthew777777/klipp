package se.gendut.klipp

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import se.gendut.klipp.engine.Mcraw

/**
 * Klipp Lab: one RAW tab in the video picker for every RAW video - Rawr's .rraw (Rawr 17U fork), MotionCam's .mcraw,
 * Cinematic RAW Studio's .CRAW (matthew777777's app) and DNG folders - from any number of folders ("sources"), added and
 * removed here; each folder is read through its own grant (the files aren't media). Each card says which kind it is.
 * The .mcraw / .rraw / DNG develop settings are the picker's (EI, rotation, quick import, log); a .CRAW asks its own on
 * import (CrawDevelopDialog). Replaces the separate MotionCam RAW and Cinematic RAW tabs (their folders become sources).
 */
object RawSources17u {
    private fun p(c: Context) = c.getSharedPreferences("klipp17u_raw", Context.MODE_PRIVATE)

    /** The folders, in the order added; the first time, the MotionCam and Cinematic RAW tabs' folders. */
    fun list(c: Context): List<Uri> {
        val s = p(c).getString("sources", null)
        if (s != null) return s.lines().filter { it.isNotBlank() }.map(Uri::parse)
        val seed = listOfNotNull(McrawFolder17u.tree(c), CrawFolder17u.tree(c)).distinct()
        save(c, seed)
        return seed
    }
    private fun save(c: Context, l: List<Uri>) { p(c).edit().putString("sources", l.joinToString("\n")).apply() }
    fun add(c: Context, u: Uri) {
        // read and write (write lets the picker's Delete remove files); read only where the folder gives no more
        runCatching { c.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onFailure { runCatching { c.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        val l = list(c)
        if (u !in l) save(c, l + u)
    }
    fun remove(c: Context, u: Uri) {
        save(c, list(c) - u)
        // the grant goes too, unless the old tabs still name the folder
        if (u != McrawFolder17u.tree(c) && u != CrawFolder17u.tree(c))
            runCatching { c.contentResolver.releasePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                .onFailure { runCatching { c.contentResolver.releasePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
    }
    /** A source's name as shown: the folder's own (Documents/Rawr RAW -> "Rawr RAW"). */
    fun label(u: Uri): String = runCatching { DocumentsContract.getTreeDocumentId(u) }.getOrNull()
        ?.substringAfterLast(':')?.substringAfterLast('/')?.ifEmpty { null } ?: "Storage"

    enum class Kind(val badge: String, val color: Color) {
        RRAW("RAWR", Color(0xFFE5484D)),
        MCRAW("MCRAW", Color(0xFF3E8BFF)),
        CRAW("CRAW", Color(0xFFF5A524)),
        DNG("DNG", Color(0xFF30A46C)),
    }
    fun kindOf(f: McrawFolder17u.File): Kind = when {
        f.dng -> Kind.DNG
        se.gendut.klipp.engine.Rraw17u.isRraw(f.name) -> Kind.RRAW
        f.name.endsWith(".craw", true) -> Kind.CRAW
        else -> Kind.MCRAW
    }

    /** Every RAW clip in every source, newest first (a source that is itself a DNG clip is one card). */
    fun files(c: Context): List<McrawFolder17u.File> {
        val out = LinkedHashMap<String, McrawFolder17u.File>()
        for (tree in list(c)) runCatching {
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val asClip = se.gendut.klipp.engine.DngSeq17u.contents(c, root)
            if (asClip != null) {
                val rn = runCatching {
                    c.contentResolver.query(root, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) to it.getLong(1) else null }
                }.getOrNull()
                out[root.toString()] = McrawFolder17u.File(root, rn?.first ?: "DNG", asClip.bytes, rn?.second ?: 0L, dng = true)
                return@runCatching
            }
            val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            c.contentResolver.query(kids, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ), null, null, null)?.use { k ->
                while (k.moveToNext()) {
                    val name = k.getString(1) ?: continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, k.getString(0))
                    if (k.getString(4) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (name.equals(".dng", true)) continue
                        val dng = se.gendut.klipp.engine.DngSeq17u.contents(c, uri) ?: continue
                        out[uri.toString()] = McrawFolder17u.File(uri, name, dng.bytes, k.getLong(3), dng = true)
                        continue
                    }
                    if (!isRawFile17u(name) && !name.endsWith(".craw", true)) continue
                    out[uri.toString()] = McrawFolder17u.File(uri, name, k.getLong(2), k.getLong(3))
                }
            }
        }
        return out.values.sortedByDescending { it.time }
    }
}

@Composable
fun ColumnScope.RawPanel17u(picked: List<Uri>, sort: PickSort17u = PickSort17u.NEWEST, refresh: Int = 0, onList: (List<Uri>) -> Unit = {}, onToggle: (Uri) -> Unit) {
    val ctx = LocalContext.current
    var sources by remember { mutableStateOf(RawSources17u.list(ctx)) }
    var reload by remember { mutableIntStateOf(0) }
    val addSource = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) { RawSources17u.add(ctx, u); sources = RawSources17u.list(ctx); reload++ }
    }
    val startAt = remember { Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments") }
    // the sources: tap × to remove one; + adds a folder
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        items(sources, key = { it.toString() }) { s ->
            Row(Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(K.SurfaceHigh).padding(start = 12.dp, end = 4.dp).testTag("raw:source:${RawSources17u.label(s)}"),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.Folder, null, tint = K.OnSurfaceVar, modifier = Modifier.size(14.dp))
                Text(RawSources17u.label(s), color = K.OnSurface, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp, end = 2.dp))
                Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).clickable { RawSources17u.remove(ctx, s); sources = RawSources17u.list(ctx); reload++ }
                    .testTag("raw:remove:${RawSources17u.label(s)}"), contentAlignment = Alignment.Center) {
                    Icon(Ic.Close, "Remove source", tint = K.OnSurfaceVar, modifier = Modifier.size(14.dp))
                }
            }
        }
        item { ToggleChip("Add source", false, { addSource.launch(startAt) }, Modifier.testTag("raw:add"), icon = Ic.Plus) }
    }
    if (sources.isEmpty()) {
        Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Add the folders your RAW video is recorded into - Rawr: Documents/Rawr RAW, MotionCam: Documents/MotionCam, " +
                "Cinematic RAW Studio: Download/RawLens (its own setting). Every .rraw, .mcraw and .CRAW file and DNG folder in them shows here, newest first. " +
                "Add as many as you like; × removes one.", color = K.OnSurfaceVar, fontSize = 15.sp)
            PillButton("Add source", { addSource.launch(startAt) }, filled = true, icon = Ic.Plus, modifier = Modifier.testTag("raw:addFirst"))
        }
        return
    }
    var refreshing by remember { mutableStateOf(false) }
    val files by produceState<List<McrawFolder17u.File>?>(null, sources, reload, refresh) { value = withContext(Dispatchers.IO) { RawSources17u.files(ctx) }; refreshing = false }
    val all = files
    // which kinds: All, or one of those present
    var only by remember { mutableStateOf<RawSources17u.Kind?>(null) }
    val kinds = all.orEmpty().map { RawSources17u.kindOf(it) }.distinct().sortedBy { it.ordinal }
    val list = all?.filter { only == null || RawSources17u.kindOf(it) == only }?.let { l ->
        when (sort) {
            PickSort17u.NEWEST -> l.sortedByDescending { it.time }
            PickSort17u.OLDEST -> l.sortedBy { it.time }
            PickSort17u.NAME -> l.sortedBy { it.name.lowercase() }
            PickSort17u.LARGEST -> l.sortedByDescending { it.bytes }
            // (the length is known once a card's preview is made)
            PickSort17u.LONGEST -> l.sortedByDescending { RawThumbs.cache[it.uri.toString()]?.seconds ?: 0.0 }
        }
    }
    LaunchedEffect(list) { onList(list.orEmpty().map { it.uri }) }
    if (kinds.size > 1) LazyRow(Modifier.fillMaxWidth().padding(vertical = 2.dp), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { ToggleChip("All kinds", only == null, { only = null }) }
        items(kinds) { k -> ToggleChip(k.badge, only == k, { only = if (only == k) null else k }, Modifier.testTag("raw:kind:${k.badge}")) }
    }
    // the develop of .rraw / .mcraw / DNG (a .CRAW asks its own on import)
    var ei by remember { mutableIntStateOf(McrawFolder17u.ei(ctx)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Develop at EI", color = K.OnSurfaceVar, fontSize = 13.sp, modifier = Modifier.help17u("Develop at EI", Help17uText.EI).padding(end = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(McrawFolder17u.EIS) { v -> ToggleChip(McrawFolder17u.eiLabel(v), ei == v, { ei = v; McrawFolder17u.setEi(ctx, v) }, Modifier.testTag("mcraw:ei$v"), help = "Develop at EI" to Help17uText.EI) }
        }
    }
    val rots = remember { mutableStateMapOf<String, Int>() }
    fun rotOf(u: Uri): Int = rots[u.toString()] ?: McrawFolder17u.rotFor(ctx, u) ?: -1
    val shownRot = picked.map { rotOf(it) }.distinct().singleOrNull()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Rotation", color = K.OnSurfaceVar, fontSize = 13.sp, modifier = Modifier.help17u("Rotation", Help17uText.ROT).padding(end = 8.dp))
        if (picked.isEmpty()) Text("select clips to turn them", color = K.OnSurfaceVar, fontSize = 12.sp)
        else LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(McrawFolder17u.ROTS) { v ->
                ToggleChip(McrawFolder17u.rotLabel(v), shownRot == v, {
                    picked.forEach { u -> McrawFolder17u.setRotFor(ctx, u, v); rots[u.toString()] = v }
                }, Modifier.testTag("mcraw:rot$v"), help = "Rotation" to Help17uText.ROT)
            }
        }
    }
    var quick by remember { mutableStateOf(McrawFolder17u.quick(ctx)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ToggleChip("Quick import", quick, { quick = !quick; McrawFolder17u.setQuick(ctx, quick) }, Modifier.testTag("mcraw:quick"),
            help = "Quick import" to Help17uText.QUICK)
    }
    var outKey by remember { mutableStateOf(McrawFolder17u.out(ctx)) }
    val outs = se.gendut.klipp.engine.OpenDrt.Input.entries.filter { it != se.gendut.klipp.engine.OpenDrt.Input.REC709 }
    DropField("Develop into", outs.map { Opt(it.key, it.label, key = it.key) }, outKey, "mcraw:out") { outKey = it; McrawFolder17u.setOut(ctx, it) }
    when {
        list == null -> Box(Modifier.fillMaxWidth().weight(1f))
        list.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f).padding(24.dp)) { Text("No .rraw, .mcraw or .CRAW files or DNG folders in these sources.", color = K.OnSurfaceVar, fontSize = 15.sp) }
        else -> {
            // a new sort or kind starts at the top
            val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            LaunchedEffect(sort, only) { grid.scrollToItem(0) }
            PickRefresh17u(refreshing, { refreshing = true; reload++ }, Modifier.fillMaxWidth().weight(1f)) {
            LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = grid,
            contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(list, key = { it.uri.toString() }) { f -> RawCard(f, picked.indexOf(f.uri) + 1, rotOf(f.uri)) { onToggle(f.uri) } }
        }
            }
        }
    }
}

/** Previews and lengths, made once per file (decoding one frame) and kept while the app runs. */
private object RawThumbs { val cache = mutableStateMapOf<String, Mcraw.Thumb>() }

@Composable
private fun RawCard(f: McrawFolder17u.File, order: Int, rotSet: Int, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val key = f.uri.toString()
    val kind = RawSources17u.kindOf(f)
    val thumb = RawThumbs.cache[key]
    LaunchedEffect(key) {
        if (RawThumbs.cache[key] == null) withContext(Dispatchers.IO) {
            when (kind) {
                RawSources17u.Kind.DNG -> se.gendut.klipp.engine.DngSeq17u.thumb(ctx, f.uri)
                RawSources17u.Kind.RRAW -> se.gendut.klipp.engine.Rraw17u.thumb(ctx, f.uri)
                RawSources17u.Kind.CRAW -> se.gendut.klipp.engine.CrawImport.thumb(ctx, f.uri)?.let { Mcraw.Thumb(it.bitmap, it.width, it.height, it.fps, it.seconds) }
                RawSources17u.Kind.MCRAW -> Mcraw.thumb(ctx, f.uri)
            }?.let { RawThumbs.cache[key] = it }
        }
    }
    // (a .CRAW is turned by its own develop, not by the picker's Rotation)
    val rot = if (kind == RawSources17u.Kind.CRAW) 0 else rotSet
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.clip(shape).background(K.SurfaceHigh)
            .then(if (order > 0) Modifier.border(3.dp, K.Primary, shape) else Modifier)
            .clickable(onClick = onClick).testTag("raw:${f.name}")
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(K.Bg)) {
            val turn = if (rot >= 0) rot else thumb?.rotation ?: 0
            val shown = remember(thumb, turn) {
                thumb?.bitmap?.let { b ->
                    if (turn == 0) b
                    else android.graphics.Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(turn.toFloat()) }, true)
                }
            }
            shown?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentScale = ContentScale.Crop) }
            thumb?.let {
                Text(
                    durText(it.seconds), color = K.OnSurface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(K.Bg.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            // which kind, each its own colour
            Text(kind.badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(kind.color).padding(horizontal = 6.dp, vertical = 2.dp).testTag("raw:badge:${kind.badge}"))
            if (order > 0) Box(
                Modifier.align(Alignment.Center).size(30.dp).clip(RoundedCornerShape(15.dp)).background(K.Primary),
                contentAlignment = Alignment.Center,
            ) { Text("$order", color = K.OnPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
        Text(f.name, color = K.OnSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp))
        val meta = listOfNotNull(
            thumb?.let {
                val turned = (if (rot >= 0) rot else it.rotation) % 180 != 0
                (if (turned) "${it.height}×${it.width}" else "${it.width}×${it.height}") + " · ${"%.0f".format(it.fps)} fps"
            },
            "%.1f GB".format(f.bytes / 1e9),
            android.text.format.DateFormat.format("d MMM HH:mm", f.time).toString(),
        ).joinToString(" · ")
        Text(meta, color = K.OnSurfaceVar, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 8.dp))
    }
}

/** Klipp Lab: how the video picker's cards are sorted (its lists and the RAW tab), kept between visits. */
enum class PickSort17u(val label: String) {
    NEWEST("Newest"), OLDEST("Oldest"), NAME("Name"), LONGEST("Longest"), LARGEST("Largest");

    companion object {
        private fun p(c: Context) = c.getSharedPreferences("klipp17u_raw", Context.MODE_PRIVATE)
        fun load(c: Context) = runCatching { valueOf(p(c).getString("sort", null) ?: "") }.getOrDefault(NEWEST)
        fun save(c: Context, s: PickSort17u) { p(c).edit().putString("sort", s.name).apply() }
        fun videos(l: List<VideoLibrary.Video>, s: PickSort17u) = when (s) {
            NEWEST -> l.sortedByDescending { it.time }
            OLDEST -> l.sortedBy { it.time }
            NAME -> l.sortedBy { it.name.lowercase() }
            LONGEST -> l.sortedByDescending { it.durationMs }
            LARGEST -> l.sortedByDescending { it.bytes }
        }
    }
}

@Composable
fun PickSortButton17u(sort: PickSort17u, onChange: (PickSort17u) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        PillButton(sort.label, { open = true }, icon = Ic.ChevronDown, filled = false, modifier = Modifier.padding(end = 8.dp).testTag("videoPicker:sort"))
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = K.SurfaceHighest) {
            PickSort17u.entries.forEach { s ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(s.label, color = if (s == sort) K.Primary else K.OnSurface, fontSize = 14.sp, fontWeight = if (s == sort) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { open = false; onChange(s) },
                    modifier = Modifier.testTag("videoPicker:sort:${s.name}"),
                )
            }
        }
    }
}
