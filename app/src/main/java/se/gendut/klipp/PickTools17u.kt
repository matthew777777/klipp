package se.gendut.klipp

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Klipp Lab: [action] each time the app comes back to the front (not the first time the page shows). */
@Composable
fun OnResume17u(action: () -> Unit) {
    val ctx = LocalContext.current
    val now = rememberUpdatedState(action)
    DisposableEffect(ctx) {
        var c: Context? = ctx
        while (c != null && c !is LifecycleOwner) c = (c as? android.content.ContextWrapper)?.baseContext
        val life = (c as? LifecycleOwner)?.lifecycle
        var first = true
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { if (first) first = false else now.value() }
        }
        life?.addObserver(obs)
        onDispose { life?.removeObserver(obs) }
    }
}

/** Klipp Lab: pull the list down to read the folder again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickRefresh17u(refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    PullToRefreshBox(refreshing, onRefresh, modifier.testTag("videoPicker:refresh"), content = content)
}

/**
 * Klipp Lab: the import picker's Delete - the picked files go from the phone. Gallery videos (MediaStore) go through the
 * system's own confirmation (Android asks before an app deletes another app's video); RAW files and DNG folders are
 * deleted through the RAW source's folder grant (a source added before this asked only to read: added again, it can).
 */
object PickDelete17u {
    fun run(ctx: Context, uris: List<Uri>, launch: (IntentSender) -> Unit, onDone: (done: Int, denied: List<Uri>) -> Unit) {
        val media = uris.filter { it.authority == MediaStore.AUTHORITY }
        val docs = uris - media.toSet()
        CoroutineScope(Dispatchers.Main).launch {
            var done = 0; val denied = ArrayList<Uri>()
            if (docs.isNotEmpty()) withContext(Dispatchers.IO) {
                for (u in docs) {
                    val ok = runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, u) }.getOrDefault(false)
                    if (ok) done++ else denied += u
                }
            }
            if (media.isNotEmpty()) {
                if (Build.VERSION.SDK_INT >= 30) runCatching { launch(MediaStore.createDeleteRequest(ctx.contentResolver, media).intentSender) }
                else for (u in media) {
                    try { if (withContext(Dispatchers.IO) { ctx.contentResolver.delete(u, null, null) } > 0) done++ }
                    catch (e: android.app.RecoverableSecurityException) { launch(e.userAction.actionIntent.intentSender); break }
                    catch (_: Exception) { denied += u }
                }
            }
            if (docs.isNotEmpty() || Build.VERSION.SDK_INT < 30) onDone(done, denied)
        }
    }

    /** The RAW source (folder grant) a file was listed from - to ask for it again with write access. */
    fun treeOf(u: Uri): Uri? = runCatching { DocumentsContract.buildTreeDocumentUri(u.authority, DocumentsContract.getTreeDocumentId(u)) }.getOrNull()
    /** Where the system's folder picker opens for that source. */
    fun startOf(tree: Uri): Uri? = runCatching { DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)) }.getOrNull()
}

/**
 * Klipp Lab: a RAW source that may only be read (added before Delete existed): the folder picker opens on it, and once
 * it is picked again (with write access) the files are deleted.
 */
@Composable
fun PickRegrantDialog17u(folder: String, onCancel: () -> Unit, onAllow: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = K.SurfaceHigh,
        title = { Text(stringResource(R.string.videopicker17u_regrant_title), color = K.OnSurface) },
        text = { Text(stringResource(R.string.videopicker17u_regrant_text, folder), color = K.OnSurfaceVar) },
        confirmButton = { FlatTextButton(onAllow, Modifier.testTag("videoPicker:regrant")) { Text(stringResource(R.string.videopicker17u_regrant_ok)) } },
        dismissButton = { FlatTextButton(onCancel) { Text(stringResource(R.string.videopicker17u_delete_cancel)) } },
    )
}

@Composable
fun PickDeleteDialog17u(count: Int, onCancel: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = K.SurfaceHigh,
        title = { Text(stringResource(R.string.videopicker17u_delete_title), color = K.OnSurface) },
        text = { Text(stringResource(R.string.videopicker17u_delete_text, count), color = K.OnSurfaceVar) },
        confirmButton = { FlatTextButton(onDelete, Modifier.testTag("videoPicker:deleteOk")) { Text(stringResource(R.string.videopicker17u_delete), color = K.Error) } },
        dismissButton = { FlatTextButton(onCancel) { Text(stringResource(R.string.videopicker17u_delete_cancel)) } },
    )
}
