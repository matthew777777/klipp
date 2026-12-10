package se.gendut.klipp

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Klipp Lab: the phone's videos with previews, for the import. The system's own pickers show no thumbnail for 10-bit
 * log video (they can't make one) and, in the files app, list leftover ".pending" files first; this one draws the
 * previews with Klipp's own decoder (as the media panel does), newest first, by folder, with the file names. Picked
 * clips come back in the order they were picked. "Files app" opens the system picker for anything else.
 */
object VideoLibrary {
    data class Video(
        val uri: Uri, val name: String, val durationMs: Long, val width: Int, val height: Int,
        /** Newest first: when it was taken (ms), else when the file changed. */
        val time: Long, val folder: String,
        /** Klipp Lab: the file's size (bytes; 0 = unknown), for sorting. */
        val bytes: Long = 0,
        /** Klipp Lab: a picture (the Pictures chip), not a video. */
        val still: Boolean = false,
    )

    /** The read permission(s) to ask for: videos (Android 13+), or storage before that. */
    fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** Full access, or (Android 14+) access to the videos the user chose. */
    /** Klipp Lab: the pictures may be read (Android 13+ asks for them apart; before that storage covers both). */
    // (the "selected photos and videos" grant is there with full video access too, so it doesn't say photos may be read:
    // only READ_MEDIA_IMAGES does; with photos chosen one by one the list holds those)
    fun hasPictures(c: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(c, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED

    /** Klipp Lab: the phone's pictures, newest first - photos as media (Klipp 0.23's pictures), for the Pictures chip. */
    fun pictures(c: Context): List<Video> {
        val out = ArrayList<Video>()
        val cols = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.SIZE,
        )
        runCatching {
            c.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols, null, null, null)?.use { k ->
                while (k.moveToNext()) {
                    val name = k.getString(1) ?: continue
                    if (name.startsWith(".")) continue
                    val taken = k.getLong(4)
                    out += Video(
                        android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, k.getLong(0)),
                        name, 0L, k.getInt(2), k.getInt(3), if (taken > 0) taken else k.getLong(5) * 1000, k.getString(6) ?: "",
                        k.getLong(7), still = true,
                    )
                }
            }
        }
        return out.sortedByDescending { it.time }
    }

    fun hasAccess(c: Context): Boolean = permissions().any { ContextCompat.checkSelfPermission(c, it) == PackageManager.PERMISSION_GRANTED }

    /** Android 14+ "select some": only the videos the user chose are visible (asking again lets them choose more). */
    fun isPartial(c: Context): Boolean = Build.VERSION.SDK_INT >= 34 &&
        ContextCompat.checkSelfPermission(c, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(c, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED

    fun query(c: Context): List<Video> {
        val out = ArrayList<Video>()
        val cols = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT, MediaStore.Video.Media.DATE_TAKEN,
            MediaStore.Video.Media.DATE_MODIFIED, MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.SIZE,
        )
        runCatching {
            c.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cols, null, null, null)?.use { k ->
                while (k.moveToNext()) {
                    val name = k.getString(1) ?: continue
                    // leftovers of unfinished recordings and hidden files
                    if (name.startsWith(".")) continue
                    val taken = k.getLong(5)
                    out += Video(
                        android.content.ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, k.getLong(0)),
                        name, k.getLong(2), k.getInt(3), k.getInt(4),
                        if (taken > 0) taken else k.getLong(6) * 1000, k.getString(7) ?: "", k.getLong(8),
                    )
                }
            }
        }
        return out.sortedByDescending { it.time }
    }
}

/** Klipp Lab: the picker's "folder" key of the RAW tab (every RAW video, RawPicker; no real folder is named so). */
private const val RAW_FOLDER = "\u0000raw"
/** Klipp Lab: the Pictures chip's key (the phone's photos, any folder). */
private const val PICS_FOLDER = "\u0000pictures"
/** Klipp Lab: the Log chip's key - the videos whose camera names a log curve in the file (PickTags17u). */
private const val LOG_FOLDER = "\u0000log"
/** Klipp Lab: the cards' tags are read two files at a time (a long list doesn't swamp the storage). */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val TAGS_IO = Dispatchers.IO.limitedParallelism(2)

/** How the picker's cards are sorted, kept between visits. */
enum class PickSort(@androidx.annotation.StringRes val label: Int) {
    NEWEST(R.string.videopicker_sort_newest), OLDEST(R.string.videopicker_sort_oldest), NAME(R.string.videopicker_sort_name),
    LONGEST(R.string.videopicker_sort_longest), LARGEST(R.string.videopicker_sort_largest);

    fun apply(l: List<VideoLibrary.Video>): List<VideoLibrary.Video> = when (this) {
        NEWEST -> l.sortedByDescending { it.time }
        OLDEST -> l.sortedBy { it.time }
        NAME -> l.sortedBy { it.name.lowercase() }
        LONGEST -> l.sortedByDescending { it.durationMs }
        LARGEST -> l.sortedByDescending { it.bytes }
    }

    companion object {
        private fun p(c: Context) = c.getSharedPreferences("klipp", Context.MODE_PRIVATE)
        fun load(c: Context) = runCatching { valueOf(p(c).getString("pickSort", null) ?: "") }.getOrDefault(NEWEST)
        fun save(c: Context, s: PickSort) { p(c).edit().putString("pickSort", s.name).apply() }
    }
}

@Composable
private fun PickSortButton(sort: PickSort, onChange: (PickSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        PillButton(stringResource(sort.label), { open = true }, icon = Ic.ChevronDown, filled = false, modifier = Modifier.padding(end = 6.dp).testTag("videoPicker:sort"))
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = K.SurfaceHighest) {
            PickSort.entries.forEach { s ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(s.label), color = if (s == sort) K.Primary else K.OnSurface, fontSize = 14.sp, fontWeight = if (s == sort) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { open = false; onChange(s) },
                    modifier = Modifier.testTag("videoPicker:sort:${s.name}"),
                )
            }
        }
    }
}

@Composable
fun VideoPickerScreen(onImport: (List<Uri>) -> Unit, onFilesApp: () -> Unit, onClose: () -> Unit, status: String? = null) {
    val ctx = LocalContext.current
    val haptics = rememberHaptics()
    var access by remember { mutableStateOf(VideoLibrary.hasAccess(ctx)) }
    var partial by remember { mutableStateOf(VideoLibrary.isPartial(ctx)) }
    var reload by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val toaster = LocalToaster.current
    // Klipp Lab: Delete - the picked files go from the phone (PickDelete17u); a gallery video asks the system first
    var askDelete by remember { mutableStateOf(false) }
    val mediaDelete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { reload++ }
    // Klipp Lab: the RAW files a read-only source couldn't delete; picking that folder again gives write access
    var regrant by remember { mutableStateOf<List<Uri>?>(null) }
    var retry by remember { mutableStateOf<List<Uri>?>(null) }
    val regrantPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        val files = regrant
        regrant = null
        if (u != null && files != null) { RawSources.add(ctx, u); retry = files }
    }
    // when the Allow access button asked (0 = the request on opening): an answer within a moment came without a dialog
    val tapped = remember { longArrayOf(0L) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = VideoLibrary.hasAccess(ctx); partial = VideoLibrary.isPartial(ctx); reload++
        // refused for good (or "Allow none" in the selection), the system no longer shows its dialog: the app's settings
        if ((!access || !VideoLibrary.hasPictures(ctx)) && tapped[0] > 0 && android.os.SystemClock.elapsedRealtime() - tapped[0] < 500) openAppSettings(ctx)
        tapped[0] = 0L
    }
    // asked once on opening; after a refusal the page offers it again (or the files app)
    LaunchedEffect(Unit) { if (!access) ask.launch(VideoLibrary.permissions()) }
    val videos by produceState<List<VideoLibrary.Video>?>(null, access, reload) {
        value = if (access) withContext(Dispatchers.IO) { VideoLibrary.query(ctx) } else emptyList()
        refreshing = false
    }
    // Klipp Lab: the lists are read again on coming back to the app (a clip just recorded, a file copied in) and on a
    // pull down (PickRefresh17u)
    OnResume17u { reload++ }
    val all = stringResource(R.string.videopicker17u_all)
    var folder by remember { mutableStateOf<String?>(null) }
    // Klipp Lab: the pictures, read when their chip is first picked (asking for them then, on Android 13+, if not given)
    var picsAllowed by remember { mutableStateOf(VideoLibrary.hasPictures(ctx)) }
    LaunchedEffect(folder) {
        if (folder == PICS_FOLDER && !VideoLibrary.hasPictures(ctx)) ask.launch(VideoLibrary.permissions())
    }
    val pictures by produceState<List<VideoLibrary.Video>?>(null, folder == PICS_FOLDER, reload, access) {
        picsAllowed = VideoLibrary.hasPictures(ctx)
        if (folder == PICS_FOLDER) { value = withContext(Dispatchers.IO) { VideoLibrary.pictures(ctx) }; refreshing = false }
    }
    // Klipp Lab: the Log chip - every video looked at (newest first), the ones found shown as they come
    var logChecked by remember { mutableIntStateOf(0) }
    LaunchedEffect(folder == LOG_FOLDER, videos) {
        val vs = videos
        if (folder != LOG_FOLDER || vs == null) return@LaunchedEffect
        logChecked = vs.count { PickTags17u.cached(it.uri) != null }
        for (v in vs) if (PickTags17u.cached(v.uri) == null) {
            withContext(TAGS_IO) { PickTags17u.of(ctx, v.uri) }
            logChecked++
        }
    }
    // picked, in the order they were picked
    var picked by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var specsOf by remember { mutableStateOf<Uri?>(null) }
    specsOf?.let { u -> ClipSpecsDialog17u(u) { specsOf = null } }
    var rawShown by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var sort by remember { mutableStateOf(PickSort.load(ctx)) }

    // (the empty pointer input keeps touches on the page's bare parts from reaching the editor under it)
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(K.Bg).pointerInput(Unit) {}.safeArea17u().testTag("videoPicker")) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Ic.Close, stringResource(R.string.videopicker17u_close)) { onClose() }
            Text(stringResource(R.string.videopicker17u_title), color = K.OnSurface, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            // Klipp Lab: the last picked video's details (codec, colour, HDR and its nits, sound, device)
            // (RAW videos too: their details come from their own metadata)
            val infoOf = picked.lastOrNull()
            if (infoOf != null) RoundIcon(Ic.Info, "Clip details", modifier = Modifier.testTag("videoPicker:info")) { specsOf = infoOf }
            // Klipp Lab: how the cards are sorted (this list and the RAW tab), kept between visits
            PickSortButton(sort) { sort = it; PickSort.save(ctx, it) }
            PillButton(stringResource(R.string.videopicker17u_files_app), { onFilesApp() }, icon = Ic.Folder, filled = false, modifier = Modifier.padding(end = 8.dp).testTag("videoPicker:files"))
        }
        // Klipp Lab: with "select some" (Android 14+) only the chosen videos are listed; asking again opens the
        // system's selection, where more can be chosen
        if (access && partial) Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.videopicker17u_partial), color = K.OnSurfaceVar, fontSize = 13.sp, modifier = Modifier.weight(1f))
            PillButton(stringResource(R.string.videopicker17u_choose), { ask.launch(VideoLibrary.permissions()) }, filled = false,
                modifier = Modifier.padding(start = 8.dp).testTag("videoPicker:choose"))
        }
        val list = if (folder == PICS_FOLDER) pictures else videos
        // Klipp Lab: what "Select all" picks – the videos shown (this folder, or the RAW tab)
        var selectable: List<Uri> = emptyList()
        when {
            // Klipp Lab: one RAW tab - .rraw (Rawr), .mcraw (MotionCam), .CRAW (Cinematic RAW Studio) and DNG folders,
            // from the sources added there (RawPanel)
            folder == RAW_FOLDER -> {
                LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { ToggleChip(all, false, { folder = null }) }
                    item { ToggleChip("RAW", true, {}) }
                    item { ToggleChip(stringResource(R.string.medialibrary_filter_images), false, { folder = PICS_FOLDER }) }
                    item { ToggleChip("Log", false, { folder = LOG_FOLDER }) }
                }
                Spacer(Modifier.height(4.dp))
                RawPanel(picked, sort, reload, { rawShown = it }) { u -> haptics.tick(); picked = if (u in picked) picked - u else picked + u }
                selectable = rawShown
            }
            !access -> Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.videopicker17u_access), color = K.OnSurfaceVar, fontSize = 15.sp)
                PillButton(stringResource(R.string.videopicker17u_allow), {
                    // asks again; when the system answers at once without a dialog, the app's settings open (above)
                    tapped[0] = android.os.SystemClock.elapsedRealtime(); ask.launch(VideoLibrary.permissions())
                }, filled = true)
            }
            list == null -> Box(Modifier.fillMaxWidth().weight(1f))
            list.isEmpty() && folder == PICS_FOLDER -> Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 14.dp)) {
                PickChips17u(all, folder, emptyList()) { folder = it }
                Text(if (picsAllowed) "No pictures on the phone." else "Allow Klipp to see your photos to add them here.", color = K.OnSurfaceVar, fontSize = 15.sp, modifier = Modifier.padding(10.dp))
                if (!picsAllowed) PillButton(stringResource(R.string.videopicker17u_allow), {
                    tapped[0] = android.os.SystemClock.elapsedRealtime(); ask.launch(VideoLibrary.permissions())
                }, filled = true, modifier = Modifier.padding(horizontal = 10.dp).testTag("videoPicker:allowPictures"))
            }
            list.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f).padding(24.dp)) {
                Text(stringResource(if (partial) R.string.videopicker17u_none_chosen else R.string.videopicker17u_none), color = K.OnSurfaceVar, fontSize = 15.sp)
            }
            else -> {
                // folders, the most used first (Camera usually); "All" = every video, newest first
                val folders = (videos ?: list).groupingBy { it.folder }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.filter { it.isNotEmpty() }
                PickChips17u(all, folder, folders) { folder = it }
                Spacer(Modifier.height(8.dp))
                val shown = (when (folder) {
                    null, PICS_FOLDER -> list
                    // (logChecked: read again as more are looked at)
                    LOG_FOLDER -> logChecked.let { list.filter { PickTags17u.cached(it.uri)?.anyLog == true } }
                    else -> list.filter { it.folder == folder }
                }.let { sort.apply(it) })
                if (folder == LOG_FOLDER) Text(
                    if (logChecked < list.size) "Looking for log video… $logChecked / ${list.size}"
                    else if (shown.isEmpty()) "No video says it was recorded in log (a clip exported by an app may not say)." else "${shown.size} log videos",
                    color = K.OnSurfaceVar, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp).testTag("videoPicker:logStatus"))
                selectable = shown.map { it.uri }
                // Klipp Lab: a new sort or folder starts at the top (the grid kept its first card, now elsewhere)
                val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                LaunchedEffect(sort, folder) { grid.scrollToItem(0) }
                PickRefresh17u(refreshing, { refreshing = true; reload++ }, Modifier.fillMaxWidth().weight(1f)) {
                LazyVerticalGrid(
                    GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = grid,
                    contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(shown, key = { it.uri.toString() }) { v ->
                        val n = picked.indexOf(v.uri) + 1
                        VideoCard(v, n) {
                            haptics.tick()
                            picked = if (n > 0) picked - v.uri else picked + v.uri
                        }
                    }
                }
                }
            }
        }
        // Klipp Lab: a RAW develop going on in the background shows here, in the page's flow (over the cards it hid the
        // chips and the first cards, and more can be picked while it develops)
        status?.let { text ->
            Text(text, color = K.OnSurface, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp)
                    .clip(RoundedCornerShape(12.dp)).background(K.SurfaceHigh).padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("mcraw:progress"))
        }
        // Klipp Lab: Select all adds every video shown that isn't picked yet - newest first shown, they go in oldest
        // first (the order they were shot); any other sort, in the order shown
        val rest = selectable.filter { it !in picked }.let { if (sort == PickSort.NEWEST) it.reversed() else it }
        if (picked.isNotEmpty() || rest.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (picked.isNotEmpty()) {
                RoundIcon(Ic.Delete, stringResource(R.string.videopicker17u_delete), tint = K.Error, modifier = Modifier.testTag("videoPicker:delete")) { askDelete = true }
                Spacer(Modifier.size(6.dp))
                PillButton(stringResource(R.string.videopicker17u_clear), { picked = emptyList() }, filled = false)
                Spacer(Modifier.size(10.dp))
            }
            if (rest.isNotEmpty()) {
                PillButton(stringResource(R.string.videopicker17u_select_all), { haptics.tick(); picked = picked + rest }, filled = false,
                    modifier = Modifier.testTag("videoPicker:selectAll"))
                Spacer(Modifier.size(10.dp))
            }
            if (picked.isNotEmpty()) PillButton(stringResource(R.string.videopicker17u_import, picked.size), { haptics.confirm(); onImport(picked) }, filled = true, on = true,
                modifier = Modifier.weight(1f).testTag("videoPicker:import"))
        }
    }
    MessageHost(Modifier.align(Alignment.TopCenter).padding(top = 72.dp), layer = 1)
    }
    fun delete(files: List<Uri>) {
        PickDelete17u.run(ctx, files, { req -> mediaDelete.launch(androidx.activity.result.IntentSenderRequest.Builder(req).build()) }) { done, denied ->
            reload++
            // a source that may only be read: asked for again (with write access), then deleted
            if (denied.isNotEmpty() && regrant == null && PickDelete17u.treeOf(denied.first()) != null) regrant = denied
            else toaster?.show(if (denied.isNotEmpty()) ctx.getString(R.string.videopicker17u_delete_denied, denied.size) else ctx.getString(R.string.videopicker17u_deleted, done))
        }
    }
    if (askDelete) PickDeleteDialog17u(picked.size, onCancel = { askDelete = false }) {
        askDelete = false
        val files = picked
        picked = emptyList()
        delete(files)
    }
    LaunchedEffect(retry) { retry?.let { f -> retry = null; delete(f) } }
    regrant?.let { files ->
        val tree = PickDelete17u.treeOf(files.first())
        PickRegrantDialog17u(tree?.let { RawSources.label(it) } ?: "", onCancel = { regrant = null }) {
            regrantPick.launch(tree?.let { PickDelete17u.startOf(it) })
        }
    }
}

@Composable
private fun VideoCard(v: VideoLibrary.Video, order: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val ctx = LocalContext.current
    val tags by produceState(if (v.still) null else PickTags17u.cached(v.uri), v.uri, v.still) {
        if (value == null && !v.still) value = withContext(TAGS_IO) { PickTags17u.of(ctx, v.uri) }
    }
    // Klipp Lab: a video MediaStore knows no length of (a folder source's card, or a file Android can't open as it is -
    // Blackmagic Camera's empty metadata fields, read through QtFixProvider): its length and size read from the file
    val fixed by produceState<Triple<Uri, Long, String>?>(null, v.uri, v.still, v.durationMs) {
        if (v.still || v.durationMs > 0) return@produceState
        value = withContext(TAGS_IO) {
            // (the file itself when Android reads it - a card from a folder source has no MediaStore length either)
            val u = QtFix17u.wrap(ctx, v.uri)
            val m = android.media.MediaMetadataRetriever()
            try {
                m.setDataSource(ctx, u)
                val d = m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val w = m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val h = m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                if (d <= 0) CrashReport.note("no length for ${v.name}: the retriever read none")
                Triple(u, d, if (w != null && h != null) "${w}×${h}" else "")
            } catch (e: Exception) {
                CrashReport.note("no length for ${v.name}: Android can't read it (${e.javaClass.simpleName} ${e.message})"); null
            } finally { runCatching { m.release() } }
        }
    }
    Column(
        Modifier.clip(shape).background(K.SurfaceHigh)
            .then(if (order > 0) Modifier.border(3.dp, K.Primary, shape) else Modifier)
            .clickable(onClick = onClick).testTag("video:${v.name}")
    ) {
        Box {
            Thumb(fixed?.first ?: v.uri, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            // Klipp Lab: the log curve the file names (or INSTA360), 10-BIT, the codec
            if (!v.still) PickTags17u.Row17u(tags, Modifier.align(Alignment.TopStart))
            Text(
                if (v.still) stringResource(R.string.medialibrary_kind_picture) else durText((fixed?.second ?: v.durationMs) / 1000.0), color = K.OnSurface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(K.Bg.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (order > 0) Box(
                Modifier.align(Alignment.Center).size(30.dp).clip(RoundedCornerShape(15.dp)).background(K.Primary),
                contentAlignment = Alignment.Center,
            ) { Text("$order", color = K.OnPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
        Text(v.name, color = K.OnSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp))
        val meta = listOfNotNull(
            if (v.width > 0 && v.height > 0) "${v.width}×${v.height}" else fixed?.third?.takeIf { it.isNotEmpty() },
            android.text.format.DateFormat.format("d MMM HH:mm", v.time).toString(),
        ).joinToString(" · ")
        Text(meta, color = K.OnSurfaceVar, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 8.dp))
    }
}

private fun openAppSettings(c: Context) {
    runCatching {
        c.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Klipp Lab: the picker's chips - All, RAW, Pictures, Log, then the video folders (the most used first). */
@Composable
private fun PickChips17u(all: String, folder: String?, folders: List<String>, onPick: (String?) -> Unit) {
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { ToggleChip(all, folder == null, { onPick(null) }) }
        item { ToggleChip("RAW", false, { onPick(RAW_FOLDER) }, Modifier.testTag("videoPicker:raw")) }
        item { ToggleChip(stringResource(R.string.medialibrary_filter_images), folder == PICS_FOLDER, { onPick(PICS_FOLDER) }, Modifier.testTag("videoPicker:pictures")) }
        item { ToggleChip("Log", folder == LOG_FOLDER, { onPick(LOG_FOLDER) }, Modifier.testTag("videoPicker:log")) }
        items(folders) { f -> ToggleChip(f, folder == f, { onPick(f) }) }
    }
}
