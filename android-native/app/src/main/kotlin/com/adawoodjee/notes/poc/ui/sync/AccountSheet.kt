package com.adawoodjee.notes.poc.ui.sync

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import com.adawoodjee.notes.poc.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.core.crypto.Keys
import com.adawoodjee.notes.core.crypto.RecoveryFormat
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.sync.RemoteKeyState
import com.adawoodjee.notes.data.sync.SyncStatus
import com.adawoodjee.notes.poc.BuildConfig
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.getInitials
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

/**
 * Dedicated `Sync & Devices` account sheet:
 * sign-in (magic link / dev OTP / dev password), profile editing, sync status & trigger,
 * recovery code setup/unlock/rotation, link-a-device guide, and destructive log-out with wipe confirm.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(
    session: AuthSession?,
    profileFullName: String?,
    profileUsername: String?,
    syncStatus: SyncStatus,
    keyState: RemoteKeyState?,
    generatedRecoveryCode: String?,
    statusMessage: String?,
    issueCount: Int,
    busy: Boolean,
    onSendOtp: (String) -> Unit,
    onVerifyOtp: (email: String, code: String) -> Unit,
    onSignInPassword: (email: String, password: String) -> Unit,
    onSaveProfile: (fullName: String, username: String) -> Unit,
    onSetupNewKey: () -> Unit,
    onUnlockWithRecoveryCode: (String) -> Unit,
    onRotateRecoveryCode: () -> Unit,
    onDismissGeneratedCode: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenIssues: () -> Unit,
    onExportNotes: () -> Unit,
    onLogOutAndWipe: () -> Unit,
    imagesAtStake: suspend () -> Int = { 0 },
    onDismiss: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var email by remember { mutableStateOf(session?.email.orEmpty()) }
    var otpCode by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var recoveryInput by remember { mutableStateOf("") }
    var fullNameInput by remember(profileFullName) { mutableStateOf(profileFullName.orEmpty()) }
    var usernameInput by remember(profileUsername) { mutableStateOf(profileUsername.orEmpty()) }
    var showLogOutConfirm by remember { mutableStateOf(false) }
    var showRotateConfirm by remember { mutableStateOf(false) }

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
            // Header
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
                        imageVector = NotesIcons.MonitorSmartphone,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (session == null) "Sync" else "Sync & Devices",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.foreground,
                    )
                }
                ChromeCircleButton(
                    label = "Close account",
                    icon = NotesIcons.Close,
                    surfaceSize = 34.dp,
                    circleSize = 32.dp,
                    onClick = onDismiss,
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                StatusBanner(text = statusMessage, compact = true)
            }

            if (session == null) {
                GroupCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Text(
                            text = if (BuildConfig.IS_DEV_STACK) {
                                "Sign in with a magic link or 6-digit code."
                            } else {
                                "Sign in to sync your encrypted notes across devices. Choose Notes PoC when opening the email link."
                            },
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = colors.mutedForeground,
                        )
                        PillInput(
                            value = email,
                            onValueChange = { email = it },
                            placeholder = "Email address",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        )
                        SoftPillButton(
                            label = "Send sign-in link",
                            enabled = !busy && email.isNotBlank(),
                            fillWidth = true,
                            onClick = { onSendOtp(email.trim()) },
                        )
                        if (BuildConfig.IS_DEV_STACK) {
                            GroupDivider(startPaddingDp = 0)
                            PillInput(
                                value = otpCode,
                                onValueChange = { otpCode = it },
                                placeholder = "6-digit code (dev)",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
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
                    }
                }
            } else {
                // Profile Card
                val avatarInitials = remember(profileFullName, profileUsername, session.email) {
                    getInitials(profileFullName, profileUsername, session.email)
                }
                val profileChanged =
                    fullNameInput.trim() != profileFullName.orEmpty().trim() ||
                        usernameInput.trim() != profileUsername.orEmpty().trim()

                SectionLabel("Account")
                GroupCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(colors.tintButton),
                            ) {
                                Text(
                                    text = avatarInitials.ifBlank { "N" },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onAccent,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profileFullName?.takeIf { it.isNotBlank() }
                                        ?: session.email?.substringBefore('@')
                                        ?: "Notes Account",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.foreground,
                                )
                                Text(
                                    text = session.email.orEmpty(),
                                    fontSize = 12.5.sp,
                                    color = colors.mutedForeground,
                                )
                            }
                        }

                        PillInput(
                            value = fullNameInput,
                            onValueChange = { fullNameInput = it },
                            placeholder = "Full name",
                            enabled = !busy,
                        )
                        PillInput(
                            value = usernameInput,
                            onValueChange = { usernameInput = it },
                            placeholder = "Username",
                            enabled = !busy,
                        )
                        PillInput(
                            value = session.email.orEmpty(),
                            onValueChange = {},
                            placeholder = "Email",
                            readOnly = true,
                        )
                        if (profileChanged) {
                            SoftPillButton(
                                label = "Save profile",
                                enabled = !busy,
                                fillWidth = true,
                                onClick = { onSaveProfile(fullNameInput.trim(), usernameInput.trim()) },
                            )
                        }
                    }
                }

                // Sync card
                SectionLabel("Sync")
                GroupCard {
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
                            Text("Cloud sync", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = colors.foreground)
                            Text(
                                text = when (syncStatus) {
                                    SyncStatus.Idle -> "Ready"
                                    SyncStatus.Syncing -> "Syncing…"
                                    is SyncStatus.Synced -> "Synced"
                                    SyncStatus.Offline -> "Offline · Saved locally"
                                    is SyncStatus.Error -> syncStatus.message.lineSequence().firstOrNull { it.isNotBlank() } ?: "Sync failed"
                                },
                                fontSize = 12.5.sp,
                                color = colors.mutedForeground,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        SoftPillButton(
                            label = "Sync now",
                            enabled = !busy && syncStatus !is SyncStatus.Syncing,
                            onClick = onSyncNow,
                        )
                    }
                    if (issueCount > 0) {
                        GroupDivider(startPaddingDp = 44)
                        GroupNavRow(
                            title = "Sync issues",
                            trailingText = "$issueCount",
                            onClick = onOpenIssues,
                        )
                    }
                }

                // Encryption & Recovery Key card
                SectionLabel("Recovery key")
                GroupCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        when (keyState) {
                            RemoteKeyState.None -> {
                                Text(
                                    "Create a 12-word recovery code to encrypt and sync your notes.",
                                    fontSize = 13.sp,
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
                                        "Enter your 12-word recovery code to unlock existing notes."
                                    } else {
                                        "Enter your 25-character recovery code to unlock existing notes."
                                    },
                                    fontSize = 13.sp,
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
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = NotesIcons.KeyRound,
                                        contentDescription = null,
                                        tint = colors.tint,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Encryption key unlocked",
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.foreground,
                                        )
                                        Text(
                                            "Rotating replaces the recovery words without re-encrypting your notes.",
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            color = colors.mutedForeground,
                                        )
                                    }
                                }
                                SoftPillButton(
                                    label = "Rotate recovery code",
                                    enabled = !busy,
                                    neutral = true,
                                    fillWidth = true,
                                    onClick = { showRotateConfirm = true },
                                )
                            }
                        }

                        if (!generatedRecoveryCode.isNullOrBlank()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.muted)
                                    .padding(12.dp),
                            ) {
                                Text("Save this recovery code:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(
                                    text = generatedRecoveryCode,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    color = colors.foreground,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = { clipboard.setText(AnnotatedString(generatedRecoveryCode)) },
                                    ) {
                                        Text("Copy", color = colors.tint)
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    TextButton(onClick = onDismissGeneratedCode) {
                                        Text("I saved it", color = colors.tint, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                // Link a device info card
                SectionLabel("Link a device")
                GroupCard {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Icon(
                            imageVector = NotesIcons.QrCode,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "To open your notes on another phone, tablet, or computer, sign in with ${session.email ?: "your email"} and enter your 12-word recovery code.",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = colors.mutedForeground,
                        )
                    }
                }

                // Destructive log out
                GroupCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !busy) { showLogOutConfirm = true }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                    ) {
                        Icon(
                            imageVector = NotesIcons.LogOut,
                            contentDescription = null,
                            tint = colors.destructive,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Log out",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.destructive,
                        )
                    }
                }
            }
        }
    }

    if (showRotateConfirm) {
        AlertDialog(
            onDismissRequest = { showRotateConfirm = false },
            containerColor = colors.popover,
            titleContentColor = colors.foreground,
            textContentColor = colors.mutedForeground,
            title = { Text("Rotate recovery code?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Your old recovery code will stop working immediately. Your notes remain encrypted with the same key.",
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                )
            },
            dismissButton = {
                TextButton(onClick = { showRotateConfirm = false }) {
                    Text("Cancel", color = colors.mutedForeground)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRotateConfirm = false
                        onRotateRecoveryCode()
                    },
                ) {
                    Text("Rotate", color = colors.tint, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    if (showLogOutConfirm) {
        // Null until it is known. The server only keeps images for days, unlike notes.
        val atStake by produceState<Int?>(null) { value = imagesAtStake() }
        AlertDialog(
            onDismissRequest = { showLogOutConfirm = false },
            containerColor = colors.popover,
            titleContentColor = colors.foreground,
            textContentColor = colors.mutedForeground,
            title = { Text("Log out of Notes?", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if ((atStake ?: 0) > 0) {
                        Text(
                            stringResource(R.string.picture_log_out),
                            color = colors.foreground,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    Text(
                        "Logging out removes your local notes, folders, and encryption key from this device. Synced notes stay safe in your account.",
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    )
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showLogOutConfirm = false
                            onExportNotes()
                        },
                    ) {
                        Text("Export", color = colors.tint)
                    }
                    TextButton(onClick = { showLogOutConfirm = false }) {
                        Text("Cancel", color = colors.mutedForeground)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = atStake != null,
                    onClick = {
                        showLogOutConfirm = false
                        onLogOutAndWipe()
                    },
                ) {
                    Text("Log out & wipe", color = colors.destructive.copy(alpha = if (atStake == null) .4f else 1f), fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}
