package com.adawoodjee.notes.poc.editor

import android.content.Context
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.ImageSegment
import com.adawoodjee.notes.core.document.LinkCardSegment
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.NoteSegment
import com.adawoodjee.notes.core.document.TextBlockSegment
import com.adawoodjee.notes.poc.ui.theme.NotesColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Bridges Compose toolbars/ViewModels to the active native [NotesEditText] instance(s)
 * without triggering Compose recomposition on normal typing keystrokes.
 */
class SegmentEditorController {
    private var activeEditorRef: WeakReference<NotesEditText>? = null
    private val segmentEditors = LinkedHashMap<String, WeakReference<NotesEditText>>()
    private var pendingDocument: NoteDocument? = null
    private var softKeyboardHidden: Boolean = false

    private val _styleState = MutableStateFlow(SelectionStyleState())
    val styleState: StateFlow<SelectionStyleState> = _styleState.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _isFocused = MutableStateFlow(false)
    val isFocused: StateFlow<Boolean> = _isFocused.asStateFlow()

    internal fun bindDocument(document: NoteDocument) {
        pendingDocument = document
    }

    internal fun attachSegmentEditor(segmentId: String, editText: NotesEditText, makeActive: Boolean) {
        segmentEditors[segmentId] = WeakReference(editText)
        editText.showSoftInputOnFocus = !softKeyboardHidden
        editText.onSelectionStyleChanged = { state ->
            if (activeEditorRef?.get() === editText) {
                _styleState.value = state
            }
        }
        editText.onHistoryChanged = { undoAvailable, redoAvailable ->
            if (activeEditorRef?.get() === editText) {
                _canUndo.value = undoAvailable
                _canRedo.value = redoAvailable
            }
        }
        editText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                setActiveEditor(editText)
            }
            val anyFocused = hasAnyFocusedEditor()
            _isFocused.value = anyFocused
            editText.externalFocusListener?.invoke(anyFocused)
        }
        if (makeActive || activeEditorRef?.get() == null) {
            setActiveEditor(editText)
        }
        _isFocused.value = hasAnyFocusedEditor()
    }

    internal fun detachSegmentEditor(segmentId: String, editText: NotesEditText) {
        if (segmentEditors[segmentId]?.get() === editText) {
            segmentEditors.remove(segmentId)
        }
        if (activeEditorRef?.get() === editText) {
            val fallback = segmentEditors.values.firstNotNullOfOrNull { it.get() }
            activeEditorRef = fallback?.let(::WeakReference)
            _styleState.value = fallback?.currentStyleState() ?: SelectionStyleState()
            _canUndo.value = fallback?.canUndo ?: false
            _canRedo.value = fallback?.canRedo ?: false
        }
        _isFocused.value = hasAnyFocusedEditor()
    }

    private fun hasAnyFocusedEditor(): Boolean =
        segmentEditors.values.any { it.get()?.hasFocus() == true }

    private fun setActiveEditor(editText: NotesEditText) {
        activeEditorRef = WeakReference(editText)
        _styleState.value = editText.currentStyleState()
        _canUndo.value = editText.canUndo
        _canRedo.value = editText.canRedo
    }

    fun toggleBold() {
        activeEditorRef?.get()?.toggleBold()
    }

    fun toggleItalic() {
        activeEditorRef?.get()?.toggleItalic()
    }

    fun toggleUnderline() {
        activeEditorRef?.get()?.toggleUnderline()
    }

    fun toggleStrike() {
        activeEditorRef?.get()?.toggleStrike()
    }

    fun toggleInlineCode() {
        activeEditorRef?.get()?.toggleInlineCode()
    }

    fun toggleHighlight(hue: HighlightHue) {
        activeEditorRef?.get()?.toggleHighlight(hue)
    }

    fun applyHighlight(hue: HighlightHue) {
        activeEditorRef?.get()?.applyHighlight(hue)
    }

    fun setSoftKeyboardHidden(hidden: Boolean) {
        softKeyboardHidden = hidden
        for (ref in segmentEditors.values) {
            ref.get()?.showSoftInputOnFocus = !hidden
        }
        val active = activeEditorRef?.get()
            ?: segmentEditors.values.firstNotNullOfOrNull { it.get() }
        active?.setSoftKeyboardHidden(hidden)
    }

    fun setBlockStyle(kind: String) {
        activeEditorRef?.get()?.setBlockStyle(kind)
    }

    fun toggleList(kind: String) {
        activeEditorRef?.get()?.toggleList(kind)
    }

    fun indentList() {
        activeEditorRef?.get()?.indentList()
    }

    fun outdentList() {
        activeEditorRef?.get()?.outdentList()
    }

    fun undo() {
        activeEditorRef?.get()?.undo()
    }

    fun redo() {
        activeEditorRef?.get()?.redo()
    }

    fun flushHtmlNow(): String {
        val doc = pendingDocument
        if (doc == null || doc.segments.size <= 1 && doc.segments.all { it is TextBlockSegment }) {
            val singleEditor = activeEditorRef?.get()
                ?: segmentEditors.values.firstNotNullOfOrNull { it.get() }
            if (singleEditor != null) {
                return singleEditor.flushHtmlNow()
            }
            return doc?.toHtml() ?: HtmlCodec.toEnrichedHtml("")
        }

        val flushedSegments = ArrayList<NoteSegment>(doc.segments.size)
        for (segment in doc.segments) {
            when (segment) {
                is TextBlockSegment -> {
                    val mounted = segmentEditors[segment.id]?.get()
                    if (mounted != null) {
                        // Commit any uncommitted undo state on this segment and extract live DocLines.
                        mounted.flushHtmlNow()
                        val liveLines = SpannableHtmlBridge.toDocLines(mounted.editableText)
                        flushedSegments.add(segment.copy(lines = liveLines))
                    } else {
                        flushedSegments.add(segment)
                    }
                }
                is LinkCardSegment -> flushedSegments.add(segment)
                is ImageSegment -> flushedSegments.add(segment)
            }
        }
        val updatedDoc = NoteDocument(flushedSegments)
        pendingDocument = updatedDoc
        return updatedDoc.toHtml()
    }

    fun applyRemoteUpdate(doc: NoteDocument): Boolean {
        val active = activeEditorRef?.get()
        if (active != null && (active.isComposing() || !active.isUserTypingIdle())) {
            return false
        }

        pendingDocument = doc
        if (doc.segments.size <= 1 && doc.segments.all { it is TextBlockSegment }) {
            val lines = (doc.segments.firstOrNull() as? TextBlockSegment)?.lines
                ?: listOf(DocLine(kind = "h1"))
            val editor = active ?: segmentEditors.values.firstNotNullOfOrNull { it.get() }
            return editor?.applyRemoteUpdate(lines) ?: true
        }

        for (segment in doc.segments) {
            if (segment is TextBlockSegment) {
                val mounted = segmentEditors[segment.id]?.get() ?: continue
                if (!mounted.applyRemoteUpdate(segment.lines)) {
                    return false
                }
            }
        }
        return true
    }

    fun dismissKeyboard() {
        softKeyboardHidden = false
        for (ref in segmentEditors.values) {
            ref.get()?.showSoftInputOnFocus = true
        }
        val editor = activeEditorRef?.get() ?: return
        editor.clearFocus()
        val imm = editor.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(editor.windowToken, 0)
    }
}

fun NotesColors.toEditorStyleColors(density: Float): EditorStyleColors = EditorStyleColors(
    foreground = foreground.toArgb(),
    mutedForeground = mutedForeground.toArgb(),
    limeTint = limeTint.toArgb(),
    background = background.toArgb(),
    codeBackground = muted.toArgb(),
    highlightDefaultBg = if (isDark) 0x55EAB308 else 0x88FEF08A.toInt(),
    linkColor = limeTint.toArgb(),
    density = density,
)

@Composable
fun SegmentEditorView(
    document: NoteDocument,
    controller: SegmentEditorController,
    colors: NotesColors,
    reduceMotion: Boolean,
    onContentDirty: () -> Unit,
    modifier: Modifier = Modifier,
    topInsetDp: Dp = 0.dp,
    bottomInsetDp: Dp = 48.dp,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val topInsetPx = with(densityObj) { topInsetDp.roundToPx() }
    val bottomInsetPx = with(densityObj) { bottomInsetDp.roundToPx() }
    val inlineSegmentVerticalPx = with(densityObj) { 6.dp.roundToPx() }
    val editorColors = remember(colors, density) { colors.toEditorStyleColors(density) }
    val latestOnDirty by rememberUpdatedState(onContentDirty)
    val latestOnFocusChanged by rememberUpdatedState(onFocusChanged)

    controller.bindDocument(document)

    val isSingleTextSegment = document.segments.isEmpty() ||
        (document.segments.size == 1 && document.segments[0] is TextBlockSegment)

    if (isSingleTextSegment) {
        val singleSegment = document.segments.firstOrNull() as? TextBlockSegment
        val segmentId = singleSegment?.id ?: "seg-0"
        val segmentLines = singleSegment?.lines ?: remember { listOf(DocLine(kind = "h1")) }

        SingleTextBlockEditor(
            segmentId = segmentId,
            lines = segmentLines,
            controller = controller,
            editorColors = editorColors,
            reduceMotion = reduceMotion,
            fillViewport = true,
            makeActiveOnAttach = true,
            topInsetPx = topInsetPx,
            bottomInsetPx = bottomInsetPx,
            onContentDirty = { latestOnDirty() },
            onFocusChanged = { latestOnFocusChanged(it) },
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            if (topInsetDp > 0.dp) {
                Spacer(modifier = Modifier.height(topInsetDp))
            }
            var firstTextAssigned = false
            for (segment in document.segments) {
                when (segment) {
                    is TextBlockSegment -> {
                        val makeActive = !firstTextAssigned
                        firstTextAssigned = true
                        SingleTextBlockEditor(
                            segmentId = segment.id,
                            lines = segment.lines,
                            controller = controller,
                            editorColors = editorColors,
                            reduceMotion = reduceMotion,
                            fillViewport = false,
                            makeActiveOnAttach = makeActive,
                            topInsetPx = inlineSegmentVerticalPx,
                            bottomInsetPx = inlineSegmentVerticalPx,
                            onContentDirty = { latestOnDirty() },
                            onFocusChanged = { latestOnFocusChanged(it) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is LinkCardSegment -> {
                        LinkCardPlaceholder(
                            segment = segment,
                            colors = colors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 6.dp),
                        )
                    }
                    is ImageSegment -> {
                        ImagePlaceholder(
                            segment = segment,
                            colors = colors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (bottomInsetDp > 0.dp) {
                Spacer(modifier = Modifier.height(bottomInsetDp))
            }
        }
    }
}

private class LoadedSegmentTag(
    var segmentId: String,
    var sourceLinesRef: List<DocLine>,
)

@Composable
private fun SingleTextBlockEditor(
    segmentId: String,
    lines: List<DocLine>,
    controller: SegmentEditorController,
    editorColors: EditorStyleColors,
    reduceMotion: Boolean,
    fillViewport: Boolean,
    makeActiveOnAttach: Boolean,
    topInsetPx: Int,
    bottomInsetPx: Int,
    onContentDirty: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val holder = remember(segmentId) { arrayOfNulls<NotesEditText>(1) }

    DisposableEffect(segmentId, controller) {
        onDispose {
            holder[0]?.let { controller.detachSegmentEditor(segmentId, it) }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            NotesEditText(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    if (fillViewport) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                isVerticalScrollBarEnabled = fillViewport
                this.reduceMotion = reduceMotion
                setContentInsets(topPx = topInsetPx, bottomPx = bottomInsetPx)
                updateThemeColors(editorColors)
                loadLines(lines)
                tag = LoadedSegmentTag(segmentId = segmentId, sourceLinesRef = lines)
                this.onContentDirty = onContentDirty
                this.externalFocusListener = onFocusChanged
                holder[0] = this
                controller.attachSegmentEditor(segmentId, this, makeActive = makeActiveOnAttach)
            }
        },
        update = { editText ->
            editText.reduceMotion = reduceMotion
            editText.onContentDirty = onContentDirty
            editText.externalFocusListener = onFocusChanged
            editText.setContentInsets(topPx = topInsetPx, bottomPx = bottomInsetPx)
            editText.updateThemeColors(editorColors)

            val loadedTag = editText.tag as? LoadedSegmentTag
            if (loadedTag == null || loadedTag.segmentId != segmentId) {
                editText.loadLines(lines)
                editText.tag = LoadedSegmentTag(segmentId = segmentId, sourceLinesRef = lines)
            } else if (loadedTag.sourceLinesRef !== lines) {
                // External document substitution (e.g. switching notes or remote sync)
                if (!editText.applyRemoteUpdate(lines)) {
                    // Preserve active local typing buffer while recording latest reference.
                    loadedTag.sourceLinesRef = lines
                } else {
                    loadedTag.sourceLinesRef = lines
                }
            }
        },
    )
}

@Composable
fun LinkCardPlaceholder(
    segment: LinkCardSegment,
    colors: NotesColors,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Link,
                contentDescription = null,
                tint = colors.limeTint,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = segment.url,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Link preview (${segment.style.name.lowercase()})",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground,
                )
            }
        }
    }
}

@Composable
fun ImagePlaceholder(
    segment: ImageSegment,
    colors: NotesColors,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Image,
                contentDescription = segment.alt.ifEmpty { "Note image" },
                tint = colors.mutedForeground,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = segment.alt.ifEmpty { "Attached image" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.foreground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = segment.attachmentId,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
