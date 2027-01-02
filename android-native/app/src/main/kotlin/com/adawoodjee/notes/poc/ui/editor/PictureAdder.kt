package com.adawoodjee.notes.poc.ui.editor

import android.content.Context
import android.net.Uri
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.data.images.ImageCodec
import com.adawoodjee.notes.data.images.ImageStore
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.editor.NotesEditText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Makes chosen pictures smaller, keeps them, and puts them where the cursor was. */
internal class PictureAdder(
    private val context: Context,
    private val store: ImageStore,
    private val scope: CoroutineScope,
    private val onAdded: () -> Unit,
    private val onTrouble: (message: Int) -> Unit,
) {
    // A decoded photo is large, so one at a time, also when more are chosen meanwhile.
    private val turn = Mutex()
    private var last: Job? = null

    /** [permission] is what lets a pasted picture be read, for as long as it is held. */
    fun add(editor: NotesEditText, uris: List<Uri>, permission: Any? = null) {
        if (uris.isEmpty()) return
        val place = editor.markPlace()
        val session = store.session()
        last = scope.launch {
            val images = ArrayList<NoteImage>()
            var trouble: Int? = null
            turn.withLock {
                for (uri in uris) {
                    try {
                        val image = withContext(Dispatchers.Default) {
                            val bytes = withContext(Dispatchers.IO) {
                                checkNotNull(context.contentResolver.openInputStream(uri)).use(ImageCodec::read)
                            }
                            bytes?.let(ImageCodec::prepare)
                        }?.let { store.add(it, session) }
                        if (image == null) trouble = R.string.picture_unsupported else images += image
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        trouble = R.string.picture_failed
                    }
                }
            }
            java.lang.ref.Reference.reachabilityFence(permission)
            editor.insertPictures(images, editor.takePlace(place))
            trouble?.let(onTrouble)
            if (images.isNotEmpty()) onAdded()
        }
    }

    /** Before the note is closed, so nothing chosen is lost. */
    suspend fun finish() {
        last?.join()
    }
}
