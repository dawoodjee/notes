package com.adawoodjee.notes.poc.ui.editor

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import com.adawoodjee.notes.core.images.LONGEST_SIDE
import com.adawoodjee.notes.core.images.Picture
import com.adawoodjee.notes.data.images.ImageCodec
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.editor.TappedPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * One picture on a dark screen. Drawn inside the app's own window, so the app lock covers it.
 * [onClose] gets the new description, or null when it is as it was.
 */
@Composable
internal fun PictureViewer(
    tapped: TappedPicture,
    editable: Boolean,
    load: suspend (id: String) -> Picture?,
    onClose: (description: String?) -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val id = tapped.image.id
    var description by rememberSaveable(id) { mutableStateOf(tapped.image.alt) }
    var picture by remember(id) { mutableStateOf<Picture?>(null) }
    var bitmap by remember(id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(id) {
        val read = load(id)
        bitmap = read?.let { withContext(Dispatchers.Default) { ImageCodec.decode(it.bytes, LONGEST_SIDE) } }
        picture = read
        // Gone, or signed out meanwhile.
        if (bitmap == null) onClose(null)
    }
    fun close() = onClose(description.trim().takeIf { editable && it != tapped.image.alt })
    BackHandler(onBack = ::close)
    LightStatusBar()

    val name = description.ifBlank { stringResource(R.string.picture) }
    Column(
        Modifier.fillMaxSize().background(Backdrop)
            // Nothing may reach the note underneath.
            .pointerInput(Unit) { detectTapGestures { } }
            .semantics { paneTitle = name }
            .safeDrawingPadding().imePadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewerButton(stringResource(R.string.picture_close), onClick = ::close)
            Spacer(Modifier.weight(1f))
            picture?.let { Actions(it, id) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            bitmap?.let { ZoomablePicture(it, name, ::close) }
        }
        if (editable || description.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                DescriptionField(description, { description = it }, editable, Modifier.weight(1f))
                if (editable) ViewerButton(stringResource(R.string.picture_remove), color = RemoveInk, onClick = onRemove)
            }
        }
    }
}

@Composable
private fun Actions(picture: Picture, id: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extension = picture.type.substringAfter('/').replace("jpeg", "jpg")
    fun failed() = Toast.makeText(context, R.string.picture_failed, Toast.LENGTH_LONG).show()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(picture.type)) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(picture.bytes) }
                }
            }.onFailure { failed() }
        }
    }
    ViewerButton(stringResource(R.string.picture_save)) {
        runCatching { save.launch("image-${id.take(8)}.$extension") }.onFailure { failed() }
    }
    ViewerButton(stringResource(R.string.picture_share)) {
        scope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) {
                    forgetShared(context)
                    File(sharedFolder(context).apply { mkdirs() }, "image-${id.take(8)}.$extension").apply { writeBytes(picture.bytes) }
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).setType(picture.type).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = ClipData.newRawUri("", uri)
                context.startActivity(Intent.createChooser(send, null))
            }.onFailure { failed() }
        }
    }
}

private fun sharedFolder(context: Context) = File(context.cacheDir, "shared")

/** The copy another app was given isn't encrypted. It is removed when the app starts, and before the next one. */
internal fun forgetShared(context: Context) {
    sharedFolder(context).deleteRecursively()
}

@Composable
private fun ZoomablePicture(bitmap: Bitmap, name: String, onClose: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val close by rememberUpdatedState(onClose)
    Image(
        bitmap = remember(bitmap) { bitmap.asImageBitmap() },
        contentDescription = name,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize().clipToBounds()
            .pointerInput(bitmap) {
                fun zoomTo(next: Float, around: Offset) {
                    val middle = Offset(size.width / 2f, size.height / 2f)
                    val to = next.coerceIn(1f, 6f)
                    offset = within((offset - (around - middle)) * (to / scale) + (around - middle), to, size.width, size.height)
                    scale = to
                }
                detectTapGestures(onDoubleTap = { zoomTo(if (scale > 1f) 1f else 3f, it) })
            }
            .pointerInput(bitmap) {
                val middle = Offset(size.width / 2f, size.height / 2f)
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var moved = Offset.Zero
                    var pinched = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        pinched = pinched || event.changes.count { it.pressed } > 1
                        moved += pan
                        if (pinched || scale > 1f) {
                            val around = event.calculateCentroid(useCurrent = false)
                            if (around != Offset.Unspecified) {
                                val next = (scale * zoom).coerceIn(1f, 6f)
                                val from = around - middle
                                offset = within((offset - from) * (next / scale) + from + pan, next, size.width, size.height)
                                scale = next
                            }
                            if (moved.getDistance() > viewConfiguration.touchSlop || zoom != 1f) event.changes.forEach { it.consume() }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                    if (!pinched && scale == 1f && moved.y > 72.dp.toPx() && moved.y > 2 * abs(moved.x)) close()
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

private fun within(offset: Offset, scale: Float, width: Int, height: Int): Offset {
    val x = width * (scale - 1) / 2
    val y = height * (scale - 1) / 2
    return Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
}

@Composable
private fun DescriptionField(value: String, onChange: (String) -> Unit, editable: Boolean, modifier: Modifier) {
    val label = stringResource(R.string.picture_description)
    val focus = LocalFocusManager.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        readOnly = !editable,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
        cursorBrush = SolidColor(Color.White),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier = modifier.semantics { contentDescription = label },
    ) { field ->
        Box(Modifier.heightIn(min = 48.dp).background(Color.White.copy(alpha = .1f), RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(label, color = Color.White.copy(alpha = .6f), fontSize = 16.sp)
            field()
        }
    }
}

@Composable
private fun ViewerButton(label: String, color: Color = Color.White, onClick: () -> Unit) {
    TextButton(onClick, Modifier.heightIn(min = 48.dp), shape = CircleShape,
        colors = ButtonDefaults.textButtonColors(containerColor = Color.White.copy(alpha = .14f), contentColor = color)) {
        Text(label, fontSize = 15.sp, maxLines = 1)
    }
}

/** White clock and battery over the dark screen, whatever the theme. */
@Composable
private fun LightStatusBar() {
    val view = LocalView.current
    DisposableEffect(view) {
        val bars = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        val status = bars?.isAppearanceLightStatusBars
        val navigation = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            if (status != null) bars.isAppearanceLightStatusBars = status
            if (navigation != null) bars.isAppearanceLightNavigationBars = navigation
        }
    }
}

private val Backdrop = Color(0xFF141416)
private val RemoveInk = Color(0xFFFFACA8)
