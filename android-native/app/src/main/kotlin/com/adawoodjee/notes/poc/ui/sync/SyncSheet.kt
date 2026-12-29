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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.core.crypto.Keys
import com.adawoodjee.notes.core.crypto.RecoveryFormat
import com.adawoodjee.notes.data.db.SyncIssueEntity
import com.adawoodjee.notes.data.security.AuthSession
import com.adawoodjee.notes.data.sync.RemoteKeyState
import com.adawoodjee.notes.data.sync.SyncStatus
import com.adawoodjee.notes.poc.BuildConfig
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
    statusMessage: String?,
    busy: Boolean,
    themePreset: ThemePreset,
    onSelectThemePreset: (ThemePreset) -> Unit,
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
    var issuesExpanded by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.popover,
        contentColor = colors.popoverForeground,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            // Header + stack badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Sync & Settings",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.foreground,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (BuildConfig.IS_DEV_STACK) colors.muted else colors.limeTint.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (BuildConfig.IS_DEV_STACK) "Dev" else "Live",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (BuildConfig.IS_DEV_STACK) colors.mutedForeground else colors.limeTint,
                    )
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    fontSize = 13.sp,
                    color = colors.limeTint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.secondary)
                        .padding(10.dp),
                )
            }

            // Sync status card
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sync status", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = colors.foreground)
                        Text(
                            text = when (syncStatus) {
                                SyncStatus.Idle -> if (session == null) "Signed out (local only)" else "Ready"
                                SyncStatus.Syncing -> "Syncing…"
                                is SyncStatus.Synced -> "Synced"
                                SyncStatus.Offline -> "Offline — edits kept on this device"
                                is SyncStatus.Error -> syncStatus.message
                            },
                            fontSize = 13.sp,
                            color = if (syncStatus is SyncStatus.Error) colors.destructive else colors.mutedForeground,
                        )
                    }
                    if (session != null) {
                        Button(
                            onClick = onSyncNow,
                            enabled = !busy && syncStatus !is SyncStatus.Syncing,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.limeTint,
                                contentColor = colors.onAccent,
                            ),
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sync now", fontSize = 13.sp)
                        }
                    }
                }
            }

            // Auth & recovery section
            if (session == null) {
                SectionCard {
                    Text("Sign in to sync", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = colors.foreground)
                    Text(
                        text = if (BuildConfig.IS_DEV_STACK) {
                            "Sends a magic link or 6-digit code."
                        } else {
                            "Sends a sign-in link to your email. Choose Notes PoC when opening it."
                        },
                        fontSize = 12.sp,
                        color = colors.mutedForeground,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onSendOtp(email.trim()) },
                            enabled = !busy && email.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.limeTint, contentColor = colors.onAccent),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Send link", fontSize = 13.sp)
                        }
                    }
                    if (BuildConfig.IS_DEV_STACK) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = otpCode,
                            onValueChange = { otpCode = it },
                            label = { Text("6-digit code (dev)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = { onVerifyOtp(email.trim(), otpCode.trim()) },
                            enabled = !busy && email.isNotBlank() && otpCode.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Verify code", fontSize = 13.sp)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password (dev only)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = { onSignInPassword(email.trim(), password) },
                            enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Sign in with password", fontSize = 13.sp)
                        }
                    }
                }
            } else {
                SectionCard {
                    Text(
                        text = session.email ?: session.userId,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = colors.foreground,
                    )
                    when (keyState) {
                        RemoteKeyState.None -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "This account doesn't have an encryption key yet.",
                                fontSize = 13.sp,
                                color = colors.mutedForeground,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = onSetupNewKey,
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = colors.limeTint, contentColor = colors.onAccent),
                            ) {
                                Text("Create recovery code")
                            }
                        }

                        is RemoteKeyState.NeedsRecoveryCode -> {
                            val format = keyState.format
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (format == RecoveryFormat.WORDS12) {
                                    "Enter your 12-word recovery code to unlock your notes:"
                                } else {
                                    "Enter your 25-character recovery code to unlock your notes:"
                                },
                                fontSize = 13.sp,
                                color = colors.mutedForeground,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = recoveryInput,
                                onValueChange = { recoveryInput = it },
                                label = {
                                    Text(if (format == RecoveryFormat.WORDS12) "word-word-..." else "XXXXX-XXXXX-...")
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (format == RecoveryFormat.WORDS12) {
                                val currentWord = remember(recoveryInput) {
                                    recoveryInput.split(Regex("[^a-zA-Z]+")).lastOrNull().orEmpty()
                                }
                                val suggestions = remember(currentWord) {
                                    if (currentWord.length >= 2) Keys.suggestRecoveryWords(currentWord, 3) else emptyList()
                                }
                                if (suggestions.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        for (word in suggestions) {
                                            Text(
                                                text = word,
                                                fontSize = 12.sp,
                                                color = colors.limeTint,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(colors.muted)
                                                    .clickable {
                                                        val prefix = recoveryInput.dropLast(currentWord.length)
                                                        recoveryInput = "$prefix$word-"
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { onUnlockWithRecoveryCode(recoveryInput.trim()) },
                                enabled = !busy && recoveryInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.limeTint, contentColor = colors.onAccent),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Unlock & sync")
                            }
                        }

                        RemoteKeyState.MatchesLocal, null -> {
                            Text(
                                "Encryption key unlocked on this device.",
                                fontSize = 12.sp,
                                color = colors.mutedForeground,
                            )
                        }
                    }

                    if (!generatedRecoveryCode.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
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
                                Text("I saved it", color = colors.limeTint)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(onClick = onSignOut) {
                        Text("Sign out", color = colors.destructive, fontSize = 13.sp)
                    }
                }
            }

            // Appearance preview (Moss / Minimal / Midnight)
            SectionCard {
                Text("Appearance preview", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = colors.foreground)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (preset in ThemePreset.entries) {
                        val selected = preset == themePreset
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) colors.limeTint.copy(alpha = 0.16f) else colors.muted)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) colors.limeTint else colors.border,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable { onSelectThemePreset(preset) }
                                .padding(vertical = 8.dp),
                        ) {
                            Text(
                                text = preset.name.lowercase().replaceFirstChar { it.uppercase() },
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) colors.limeTint else colors.foreground,
                            )
                        }
                    }
                }
            }

            // Expandable Sync Issues
            if (issues.isNotEmpty()) {
                SectionCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { issuesExpanded = !issuesExpanded },
                    ) {
                        Text(
                            text = if (issues.size == 1) "1 sync issue" else "${issues.size} sync issues",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = colors.destructive,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = if (issuesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                        )
                    }
                    AnimatedVisibility(visible = issuesExpanded) {
                        Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (issue in issues) {
                                Text(
                                    text = issue.message,
                                    fontSize = 12.sp,
                                    color = colors.mutedForeground,
                                )
                            }
                        }
                    }
                }
            }

            // Dev-only benchmark helper
            if (BuildConfig.IS_DEV_STACK) {
                SectionCard {
                    Text("Benchmarking (dev)", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colors.foreground)
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = onCreateStressNote,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Create 5,000-line test note")
                    }
                }
            }

            // About section matching lib/about.ts
            SectionCard {
                Text(
                    text = "Notes PoC ${BuildConfig.VERSION_NAME}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = colors.foreground,
                )
                Text(
                    text = "A calm place to think in the AI age. Free & open source.",
                    fontSize = 13.sp,
                    color = colors.mutedForeground,
                )
                Spacer(modifier = Modifier.height(8.dp))
                val links = listOf(
                    "Made by Adam Dawoodjee" to "https://adam.dawoodjee.com",
                    "Website" to "https://www.notes.casa",
                    "Source code" to "https://github.com/dawoodjee/notes",
                )
                links.forEachIndexed { idx, (label, url) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                runCatching { context.startActivity(intent) }
                            }
                            .padding(vertical = 8.dp),
                    ) {
                        Text(label, fontSize = 14.sp, color = colors.foreground, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(16.dp))
                    }
                    if (idx < links.lastIndex) {
                        HorizontalDivider(color = colors.border, thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    val colors = NotesThemeTokens.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.border, shape)
            .padding(14.dp),
    ) {
        content()
    }
}
