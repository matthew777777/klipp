package se.gendut.klipp

import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
 * Klipp Lab: MotionCam RAW in the video picker. The .mcraw files of one folder (picked once, Documents/MotionCam by
 * default – the files aren't media, so only the folder's own grant reads them), each with a preview of its middle
 * frame, its length and size; picked like the videos (numbered, in order) and developed to S-Log3 on import. The EI
 * chips set where the sensor's clip lands in the S-Log3 (as on a log camera).
 */
object McrawFolder17u {
    private fun p(c: Context) = c.getSharedPreferences("klipp17u_mcraw", Context.MODE_PRIVATE)
    fun tree(c: Context): Uri? = p(c).getString("tree", null)?.let(Uri::parse)
    fun setTree(c: Context, u: Uri) { p(c).edit().putString("tree", u.toString()).apply() }
    /** The EI the files are developed at (the sensor's clip log2(EI/25) stops over 18 % grey). */
    /** 0 = Auto (measured per file, see McrawConvert.autoEi). */
    fun ei(c: Context): Int = p(c).getInt("ei2", 0)
    /** Klipp Lab: import a quick half-size develop first (the full one follows in the background). */
    fun quick(c: Context): Boolean = p(c).getBoolean("quick", true)
    fun setQuick(c: Context, on: Boolean) { p(c).edit().putBoolean("quick", on).apply() }
    fun setEi(c: Context, ei: Int) { p(c).edit().putInt("ei2", ei).apply() }
    /** The chips: 0 = Auto. */
    val EIS = listOf(0, 400, 800, 1600, 3200)
    fun eiLabel(v: Int) = if (v <= 0) "Auto" else "$v"
    /** The output the files are developed into (an OpenDrt.Input key; S-Log3 / S-Gamut3.Cine by default). */
    fun out(c: Context): String = p(c).getString("out", null) ?: se.gendut.klipp.engine.OpenDrt.Input.SLOG3.key

    /**
     * Klipp Lab: a file's turn, chosen in the picker for the clips selected: Auto (MotionCam's own "orientation", see
     * Mcraw.rotationOf) or 0 / 90 / 180 / 270 (clockwise). With MotionCam's "Lock orientation" on, the file holds the
     * orientation locked. Kept per file: the placeholder and every develop of it use it.
     */
    val ROTS = listOf(-1, 0, 90, 180, 270)
    fun rotLabel(v: Int) = if (v < 0) "Auto" else "$v°"
    /** The turn chosen for this file, null = Auto. */
    fun rotFor(c: Context, src: Uri): Int? = p(c).getInt("rot:$src", -1).takeIf { it >= 0 }
    /** Sets [src]'s turn ([r] < 0: Auto). */
    fun setRotFor(c: Context, src: Uri, r: Int) {
        p(c).edit().apply { if (r >= 0) putInt("rot:$src", r) else remove("rot:$src") }.apply()
    }
    fun setOut(c: Context, k: String) { p(c).edit().putString("out", k).apply() }

    /** [dng]: a folder of DNG frames (PhotonCamera's raw video, CinemaDNG), see DngSeq17u. */
    class File(val uri: Uri, val name: String, val bytes: Long, val time: Long, val dng: Boolean = false)

    fun list(c: Context): List<File> {
        val tree = tree(c) ?: return emptyList()
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val out = ArrayList<File>()
        // Klipp Lab: the picked folder can itself be a DNG clip (a PhotonCamera VID_… folder): it is listed as one, with
        // the sound beside its frames - not its hidden .dng folder on its own
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        se.gendut.klipp.engine.DngSeq17u.contents(c, root)?.let { dng ->
            val rootName = runCatching {
                c.contentResolver.query(root, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) to it.getLong(1) else null }
            }.getOrNull()
            out += File(root, rootName?.first ?: "DNG", dng.bytes, rootName?.second ?: 0L, dng = true)
            return out
        }
        runCatching {
            c.contentResolver.query(kids, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ), null, null, null)?.use { k ->
                while (k.moveToNext()) {
                    val name = k.getString(1) ?: continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, k.getString(0))
                    // Klipp Lab: a folder of DNG frames is a clip too (PhotonCamera's raw video, CinemaDNG)
                    if (k.getString(4) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (name.equals(".dng", true)) continue
                        val dng = se.gendut.klipp.engine.DngSeq17u.contents(c, uri) ?: continue
                        out += File(uri, name, dng.bytes, k.getLong(3), dng = true)
                        continue
                    }
                    // Klipp Lab: Rawr's RAW video (.rraw) beside MotionCam's
                    if (!name.endsWith(".mcraw", true) && !se.gendut.klipp.engine.Rraw17u.isRraw(name)) continue
                    out += File(uri, name, k.getLong(2), k.getLong(3))
                }
            }
        }
        return out.sortedByDescending { it.time }
    }
}
