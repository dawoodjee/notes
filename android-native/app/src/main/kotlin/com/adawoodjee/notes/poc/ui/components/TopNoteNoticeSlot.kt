package com.adawoodjee.notes.poc.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/**
 * Priority-ordered notices for the single inline slot above a note's title.
 * Lower [priority] wins so a calm single line never stacks banners over writing.
 */
sealed class NoteNotice(val priority: Int, val message: String, val dismissible: Boolean) {
    data class DecryptFailed(
        val detail: String = "Couldn't decrypt this note with the current key.",
    ) : NoteNotice(priority = 0, message = detail, dismissible = false)

    data class NotSavedYet(
        val detail: String = "Not saved yet. Retrying…",
    ) : NoteNotice(priority = 1, message = detail, dismissible = false)

    data class SyncIssue(val detail: String) : NoteNotice(priority = 2, message = detail, dismissible = true)

    data object Offline : NoteNotice(priority = 3, message = "Offline — edits stay on this device.", dismissible = true)

    data object SignedOutLocalOnly : NoteNotice(
        priority = 4,
        message = "Saved only on this device. Sign in to sync.",
        dismissible = true,
    )
}

fun highestPriorityNotice(notices: List<NoteNotice>): NoteNotice? =
    notices.minByOrNull { it.priority }

@Composable
fun TopNoteNoticeSlot(
    notice: NoteNotice?,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = NotesThemeTokens.reduceMotion

    if (reduceMotion) {
        if (notice != null) {
            NoticePill(notice = notice, onAction = onAction, onDismiss = onDismiss, modifier = modifier)
        }
    } else {
        AnimatedVisibility(
            visible = notice != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
            modifier = modifier,
        ) {
            if (notice != null) {
                NoticePill(notice = notice, onAction = onAction, onDismiss = onDismiss)
            }
        }
    }
}

@Composable
private fun NoticePill(
    notice: NoteNotice,
    onAction: (() -> Unit)?,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = NotesThemeTokens.colors
    val isError = notice is NoteNotice.DecryptFailed || notice is NoteNotice.NotSavedYet
    val tint = if (isError) colors.destructive else colors.mutedForeground
    val bg = if (isError) colors.destructive.copy(alpha = 0.08f) else colors.secondary
    val shape = RoundedCornerShape(12.dp)
    val icon = when (notice) {
        is NoteNotice.DecryptFailed -> Icons.Rounded.Lock
        is NoteNotice.NotSavedYet, is NoteNotice.SyncIssue -> Icons.Rounded.ErrorOutline
        NoteNotice.Offline -> Icons.Rounded.CloudOff
        NoteNotice.SignedOutLocalOnly -> Icons.Rounded.Info
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, if (isError) colors.destructive.copy(alpha = 0.25f) else colors.border, shape)
            .then(if (onAction != null) Modifier.clickable(onClick = onAction) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = notice.message,
            color = if (isError) colors.destructive else colors.foreground,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f),
        )
        if (notice.dismissible && onDismiss != null) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss notice",
                tint = colors.mutedForeground,
                modifier = Modifier
                    .size(18.dp)
                    .clickable(onClick = onDismiss),
            )
        }
    }
}
