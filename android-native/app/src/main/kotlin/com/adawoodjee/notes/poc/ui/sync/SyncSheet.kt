package com.adawoodjee.notes.poc.ui.sync

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.core.crypto.Keys
import com.adawoodjee.notes.core.crypto.RecoveryFormat
import com.adawoodjee.notes.data.db.SyncIssueEntity
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.sync.RemoteKeyState
import com.adawoodjee.notes.data.sync.SyncStatus
import com.adawoodjee.notes.poc.BuildConfig
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.theme.AppearanceMode
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import com.adawoodjee.notes.poc.ui.theme.ThemePreset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncSheet(
    session: AuthSession?,
    syncStatus: SyncStatus,
    keyState: RemoteKeyState?,
    generatedRecoveryCode: String?,
    issues: List<SyncIssueEntity>,
    initialExpandIssues: Boolean,
    statusMessage: String?,
    busy: Boolean,
    themePreset: ThemePreset,
    appearanceMode: AppearanceMode,
    showSyncNotices: Boolean,
    blockSpacingEnabled: Boolean,
    onSelectThemePreset: (ThemePreset) -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onToggleShowSyncNotices: (Boolean) -> Unit,
    onToggleBlockSpacing: (Boolean) -> Unit,
    onSendOtp: (String) -> Unit,
    onVerifyOtp: (email: String, code: String) -> Unit,
    onSignInPassword: (email: String, password: String) -> Unit,
    onSetupNewKey: () -> Unit,
    onUnlockWithRecoveryCode: (String) -> Unit,
    onDismissGeneratedCode: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    onCreateStressNote: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var email by remember { mutableStateOf(session?.email.orEmpty()) }
    var otpCode by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var recoveryInput by remember { mutableStateOf("") }
    var issuesExpanded by remember(initialExpandIssues) { mutableStateOf(initialExpandIssues) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = colors.popover,
        contentColor = colors.popoverForeground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 18.dp, bottom = 34.dp),
        ) {
            // Header: Settings icon + "Settings" + ✕ circle (matches iphone-settings-dark.jpg)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = NotesIcons.Settings,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Settings",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.foreground,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.muted)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (BuildConfig.IS_DEV_STACK) "Dev" else "Live",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.mutedForeground,
                        )
                    }
                }
                ChromeCircleButton(
                    label = "Close settings",
                    icon = NotesIcons.Close,
                    surfaceSize = 34.dp,
                    circleSize = 32.dp,
                    onClick = onDismiss,
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    fontSize = 13.sp,
                    color = colors.tint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.tintFill.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }

            // Group 1: Sync + Sign-in + Expandable Sync issues
            GroupCard {
                // Sync status row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = NotesIcons.Sync,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sync", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = colors.foreground)
                        Text(
                            text = when (syncStatus) {
                                SyncStatus.Idle -> if (session == null) "Signed out · local only" else (session.email ?: "Ready")
                                SyncStatus.Syncing -> "Syncing…"
                                is SyncStatus.Synced -> "${session?.email ?: "Account"} · Synced"
                                SyncStatus.Offline -> "Offline · edits kept on this device"
                                is SyncStatus.Error -> syncStatus.message
                            },
                            fontSize = 12.5.sp,
                            color = if (syncStatus is SyncStatus.Error) colors.destructive else colors.mutedForeground,
                        )
                    }
                    if (session != null) {
                        SoftPillButton(
                            label = "Sync now",
                            enabled = !busy && syncStatus !is SyncStatus.Syncing,
                            onClick = onSyncNow,
                        )
                    }
                }

                GroupDivider()

                // Sync issues expandable row
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = issues.isNotEmpty()) { issuesExpanded = !issuesExpanded }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Sync issues", fontSize = 14.5.sp, color = colors.foreground)
                            Text(
                                text = when (issues.size) {
                                    0 -> "None"
                                    1 -> "1 unresolved issue"
                                    else -> "${issues.size} unresolved issues"
                                },
                                fontSize = 12.5.sp,
                                color = if (issues.isNotEmpty()) Color(0xFFD9A036) else colors.mutedForeground,
                            )
                        }
                        if (issues.isNotEmpty()) {
                            Icon(
                                imageVector = NotesIcons.ChevronRight,
                                contentDescription = null,
                                tint = colors.mutedForeground,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    AnimatedVisibility(visible = issuesExpanded && issues.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                        ) {
                            for (issue in issues) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.secondary)
                                        .padding(10.dp),
                                ) {
                                    Text(
                                        text = issue.message,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = colors.foreground,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (issue.occurrences > 1) {
                                        Text(
                                            text = "×${issue.occurrences}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.mutedForeground,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                GroupDivider()

                // Auth / Recovery sub-block
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                ) {
                    if (session == null) {
                        Text(
                            text = if (BuildConfig.IS_DEV_STACK) {
                                "Sign in with a magic link or 6-digit code."
                            } else {
                                "Sign in to sync. Choose Notes PoC when opening the email link."
                            },
                            fontSize = 12.5.sp,
                            color = colors.mutedForeground,
                        )
                        PillInput(
                            value = email,
                            onValueChange = { email = it },
                            placeholder = "Email address",
                        )
                        SoftPillButton(
                            label = "Send sign-in link",
                            enabled = !busy && email.isNotBlank(),
                            fillWidth = true,
                            onClick = { onSendOtp(email.trim()) },
                        )
                        if (BuildConfig.IS_DEV_STACK) {
                            PillInput(value = otpCode, onValueChange = { otpCode = it }, placeholder = "6-digit code (dev)")
                            SoftPillButton(
                                label = "Verify code",
                                enabled = !busy && email.isNotBlank() && otpCode.isNotBlank(),
                                neutral = true,
                                fillWidth = true,
                                onClick = { onVerifyOtp(email.trim(), otpCode.trim()) },
                            )
                            PillInput(
                                value = password,
                                onValueChange = { password = it },
                                placeholder = "Password (dev only)",
                                isPassword = true,
                            )
                            SoftPillButton(
                                label = "Sign in with password",
                                enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                                neutral = true,
                                fillWidth = true,
                                onClick = { onSignInPassword(email.trim(), password) },
                            )
                        }
                    } else {
                        when (keyState) {
                            RemoteKeyState.None -> {
                                Text(
                                    "Create a recovery code to start encrypted sync.",
                                    fontSize = 12.5.sp,
                                    color = colors.mutedForeground,
                                )
                                SoftPillButton(
                                    label = "Create recovery code",
                                    enabled = !busy,
                                    fillWidth = true,
                                    onClick = onSetupNewKey,
                                )
                            }

                            is RemoteKeyState.NeedsRecoveryCode -> {
                                val format = keyState.format
                                Text(
                                    text = if (format == RecoveryFormat.WORDS12) {
                                        "Enter your 12-word recovery code to unlock your notes."
                                    } else {
                                        "Enter your 25-character recovery code to unlock your notes."
                                    },
                                    fontSize = 12.5.sp,
                                    color = colors.mutedForeground,
                                )
                                PillInput(
                                    value = recoveryInput,
                                    onValueChange = { recoveryInput = it },
                                    placeholder = if (format == RecoveryFormat.WORDS12) "word-word-..." else "XXXXX-XXXXX-...",
                                )
                                if (format == RecoveryFormat.WORDS12) {
                                    val currentWord = remember(recoveryInput) {
                                        recoveryInput.split(Regex("[^a-zA-Z]+")).lastOrNull().orEmpty()
                                    }
                                    val suggestions = remember(currentWord) {
                                        if (currentWord.length >= 2) Keys.suggestRecoveryWords(currentWord, 3) else emptyList()
                                    }
                                    if (suggestions.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            for (word in suggestions) {
                                                Text(
                                                    text = word,
                                                    fontSize = 12.sp,
                                                    color = colors.tint,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(colors.muted)
                                                        .clickable {
                                                            recoveryInput = recoveryInput.dropLast(currentWord.length) + "$word-"
                                                        }
                                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                SoftPillButton(
                                    label = "Unlock & sync",
                                    enabled = !busy && recoveryInput.isNotBlank(),
                                    fillWidth = true,
                                    onClick = { onUnlockWithRecoveryCode(recoveryInput.trim()) },
                                )
                            }

                            RemoteKeyState.MatchesLocal, null -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        "Encryption key unlocked.",
                                        fontSize = 12.5.sp,
                                        color = colors.mutedForeground,
                                    )
                                    Text(
                                        text = "Sign out",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.destructive,
                                        modifier = Modifier.clickable(onClick = onSignOut),
                                    )
                                }
                            }
                        }

                        if (!generatedRecoveryCode.isNullOrBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.muted)
                                    .padding(12.dp),
                            ) {
                                Text("Save this recovery code:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = generatedRecoveryCode,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    color = colors.foreground,
                                )
                                TextButton(onClick = onDismissGeneratedCode) {
                                    Text("I saved it", color = colors.tint)
                                }
                            }
                        }

                        if (keyState !is RemoteKeyState.MatchesLocal && keyState != null) {
                            Text(
                                text = "Sign out",
                                fontSize = 13.sp,
                                color = colors.destructive,
                                modifier = Modifier.clickable(onClick = onSignOut),
                            )
                        }
                    }
                }
            }

            // Group 2: Appearance (System / Light / Dark + Moss / Minimal / Lime / Midnight)
            GroupCard {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                ) {
                    Text("Appearance", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = colors.foreground)

                    // Segmented System / Light / Dark
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.secondary)
                            .border(0.5.dp, colors.border, RoundedCornerShape(999.dp))
                            .padding(3.dp),
                    ) {
                        for (mode in AppearanceMode.entries) {
                            val selected = mode == appearanceMode
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) colors.card else Color.Transparent)
                                    .clickable { onSelectAppearanceMode(mode) }
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) colors.foreground else colors.mutedForeground,
                                )
                            }
                        }
                    }

                    // Theme chips
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        for (preset in ThemePreset.entries) {
                            val selected = preset == themePreset
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.tintFill.copy(alpha = 0.22f) else colors.secondary)
                                    .border(
                                        width = if (selected) 1.dp else 0.5.dp,
                                        color = if (selected) colors.tint else colors.border,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelectThemePreset(preset) }
                                    .padding(vertical = 8.dp),
                            ) {
                                Text(
                                    text = preset.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) colors.foreground else colors.mutedForeground,
                                )
                            }
                        }
                    }
                }
            }

            // Group 3: Writing & Sync notices
            GroupCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Space after headings and lists", fontSize = 15.sp, color = colors.foreground)
                        Text(
                            text = "Adds subtle vertical room under headings and lists without changing the note text.",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = colors.mutedForeground,
                        )
                    }
                    Switch(
                        checked = blockSpacingEnabled,
                        onCheckedChange = onToggleBlockSpacing,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.tintButton,
                            uncheckedThumbColor = colors.mutedForeground,
                            uncheckedTrackColor = colors.muted,
                            uncheckedBorderColor = colors.border,
                        ),
                    )
                }

                GroupDivider()

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sync notices", fontSize = 15.sp, color = colors.foreground)
                        Text(
                            text = "Show the header LED for any sync issue. Persistent issues (4+ times or 24h+) always light up.",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = colors.mutedForeground,
                        )
                    }
                    Switch(
                        checked = showSyncNotices,
                        onCheckedChange = onToggleShowSyncNotices,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.tintButton,
                            uncheckedThumbColor = colors.mutedForeground,
                            uncheckedTrackColor = colors.muted,
                            uncheckedBorderColor = colors.border,
                        ),
                    )
                }
            }

            // Dev-only benchmark helper
            if (BuildConfig.IS_DEV_STACK) {
                GroupCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                    ) {
                        Text("Benchmarking (dev)", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colors.foreground)
                        SoftPillButton(
                            label = "Create 5,000-line test note",
                            enabled = !busy,
                            neutral = true,
                            fillWidth = true,
                            onClick = onCreateStressNote,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Standalone About sheet opened directly from the list menu's version row (`Notes ... Beta`).
 * Closes straight back to the list with X, never dropping into Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutSheet(
    onDismiss: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = colors.popover,
        contentColor = colors.popoverForeground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 18.dp, bottom = 34.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "About",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.foreground,
                    modifier = Modifier.weight(1f),
                )
                ChromeCircleButton(
                    label = "Close about",
                    icon = NotesIcons.Close,
                    surfaceSize = 34.dp,
                    circleSize = 32.dp,
                    onClick = onDismiss,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp, horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = NotesIcons.SmileMark,
                    contentDescription = null,
                    tint = colors.foreground,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Notes",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.foreground,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.tintFill.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Beta",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.tint,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME}",
                    fontSize = 13.sp,
                    color = colors.mutedForeground,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "A calm place to think in the AI age. Free & open source.",
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = colors.foreground,
                )
            }

            GroupCard {
                val links = listOf(
                    Triple("Made by Adam Dawoodjee", "adam.dawoodjee.com", "https://adam.dawoodjee.com"),
                    Triple("Website", "www.notes.casa", "https://www.notes.casa"),
                    Triple("Source code", "github.com/dawoodjee/notes", "https://github.com/dawoodjee/notes"),
                )
                links.forEachIndexed { index, (label, subtitle, url) ->
                    if (index > 0) GroupDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, fontSize = 15.sp, color = colors.foreground)
                            Text(subtitle, fontSize = 12.5.sp, color = colors.mutedForeground)
                        }
                        Icon(
                            imageVector = NotesIcons.ExternalLink,
                            contentDescription = null,
                            tint = colors.mutedForeground.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupCard(content: @Composable () -> Unit) {
    val colors = NotesThemeTokens.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(0.5.dp, colors.border, shape),
    ) {
        content()
    }
}

@Composable
private fun GroupDivider() {
    val colors = NotesThemeTokens.colors
    HorizontalDivider(
        color = colors.border.copy(alpha = 0.7f),
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = 14.dp),
    )
}

@Composable
private fun PillInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
) {
    val colors = NotesThemeTokens.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.secondary)
            .border(0.75.dp, colors.border, shape)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) {
            Text(text = placeholder, color = colors.mutedForeground, fontSize = 14.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(color = colors.foreground, fontSize = 14.sp),
            cursorBrush = SolidColor(colors.tint),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SoftPillButton(
    label: String,
    enabled: Boolean,
    neutral: Boolean = false,
    fillWidth: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val bg = when {
        !enabled -> colors.muted
        neutral -> colors.secondary
        else -> colors.tintButton
    }
    val fg = when {
        !enabled -> colors.mutedForeground
        neutral -> colors.foreground
        else -> colors.onAccent
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .then(
                if (neutral) Modifier.border(0.5.dp, colors.border, RoundedCornerShape(999.dp)) else Modifier,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
