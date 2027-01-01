package com.adawoodjee.notes.poc.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.data.db.AccountDeletionEntity
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Full-screen overlay shown when the signed-in account has a pending grace-period deletion.
 * Sync is paused while this device keeps its encrypted local copy untouched.
 */
@Composable
fun AccountSuspendedOverlay(
    pending: AccountDeletionEntity,
    busy: Boolean,
    errorMessage: String?,
    onCancelDeletion: () -> Unit,
    onExportNotes: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val formattedDate = runCatching {
        Instant.parse(pending.purgeAfter)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
    }.getOrDefault(pending.purgeAfter)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.widthIn(max = 380.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(colors.destructive.copy(alpha = 0.14f)),
            ) {
                Icon(
                    imageVector = NotesIcons.UserX,
                    contentDescription = null,
                    tint = colors.destructive,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = "Account scheduled for deletion",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = colors.foreground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Sync is paused. Your account and cloud data are scheduled to be permanently deleted on $formattedDate. Notes on this device remain safe until then.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = colors.mutedForeground,
                textAlign = TextAlign.Center,
            )
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    fontSize = 13.sp,
                    color = colors.destructive,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            SoftPillButton(
                label = if (busy) "Cancelling…" else "Cancel deletion",
                enabled = !busy,
                fillWidth = true,
                onClick = onCancelDeletion,
            )
            SoftPillButton(
                label = "Export notes (.zip)",
                enabled = !busy,
                neutral = true,
                fillWidth = true,
                onClick = onExportNotes,
            )
        }
    }
}

/**
 * One-time notice displayed after this device wipes itself because the server confirmed
 * the account was purged.
 */
@Composable
fun AccountPurgedNoticeDialog(
    onDismiss: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.popover,
        titleContentColor = colors.foreground,
        textContentColor = colors.mutedForeground,
        title = {
            Text("Account deleted", fontWeight = FontWeight.SemiBold)
        },
        text = {
            Text(
                "Your account deletion finished after the 30-day grace period, so this device erased its local copy of your notes.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("OK", color = colors.tint, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}
