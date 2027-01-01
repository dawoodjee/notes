package com.adawoodjee.notes.poc.ui.sync

import android.content.Intent
import android.net.Uri
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.ui.platform.LocalConfiguration
import com.adawoodjee.notes.poc.ui.theme.SilenceTimeout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adawoodjee.notes.core.folder.FolderItem
import com.adawoodjee.notes.data.db.SyncIssueEntity
import com.adawoodjee.notes.poc.BuildConfig
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import com.adawoodjee.notes.poc.ui.components.ChromeCircleButton
import com.adawoodjee.notes.poc.ui.components.NotesIcons
import com.adawoodjee.notes.poc.ui.security.PinSetupDialog
import com.adawoodjee.notes.poc.ui.theme.AppearanceMode
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import com.adawoodjee.notes.poc.ui.theme.ThemePreset

enum class SettingsPage {
    ROOT,
    APPEARANCE,
    WRITING,
    SECURITY,
    DATA,
    EXPORT,
    IMPORT,
    COUNTS,
    DELETE_ACCOUNT,
    ADVANCED,
}

data class WeeklyCountsUiState(
    val enabled: Boolean,
    val days: String?,
    val time: String?,
    val used: String?,
)

private val LOCK_TIMEOUT_OPTIONS = listOf(
    "Immediately" to 0L,
    "5 min" to 5L * 60L * 1000L,
    "1 hour" to 60L * 60L * 1000L,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    isSignedIn: Boolean,
    initialPage: SettingsPage = SettingsPage.ROOT,
    themePreset: ThemePreset,
    appearanceMode: AppearanceMode,
    themeScopeAllDevices: Boolean,
    midnightAutoEnabled: Boolean = false,
    midnightHeaderIconEnabled: Boolean = true,
    blockSpacingEnabled: Boolean,
    showSyncNotices: Boolean,
    lockEnabled: Boolean,
    lockAfterMs: Long,
    biometricAvailable: Boolean,
    hasPin: Boolean,
    weeklyCounts: WeeklyCountsUiState,
    folders: List<FolderItem>,
    issues: List<SyncIssueEntity>,
    dataMessage: String?,
    deleteError: String?,
    busy: Boolean,
    onSelectThemePreset: (ThemePreset) -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onSelectThemeScopeAllDevices: (Boolean) -> Unit,
    onToggleMidnightAuto: (Boolean) -> Unit = {},
    onToggleMidnightHeaderIcon: (Boolean) -> Unit = {},
    onToggleBlockSpacing: (Boolean) -> Unit,
    onToggleShowSyncNotices: (Boolean) -> Unit,
    onToggleLockEnabled: (Boolean) -> Unit,
    onSelectLockAfterMs: (Long) -> Unit,
    onSavePin: (String) -> Unit,
    onRemovePin: () -> Unit,
    onToggleWeeklyCounts: (Boolean) -> Unit,
    onExportZip: (scopeKind: String, folderId: String?) -> Unit,
    onImportZip: (intoNewFolder: Boolean) -> Unit,
    onRequestAccountDeletion: () -> Unit,
    onClearIssues: () -> Unit,
    onCreateStressNote: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var page by remember(initialPage) { mutableStateOf(initialPage) }
    var showPinSetup by remember { mutableStateOf(false) }

    val navigateBack: () -> Unit = {
        page = when (page) {
            SettingsPage.EXPORT,
            SettingsPage.IMPORT,
            SettingsPage.COUNTS,
            SettingsPage.DELETE_ACCOUNT,
            -> SettingsPage.DATA
            SettingsPage.ROOT -> {
                onDismiss()
                SettingsPage.ROOT
            }
            else -> SettingsPage.ROOT
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = colors.popover,
        contentColor = colors.popoverForeground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        BackHandler(enabled = page != SettingsPage.ROOT) { navigateBack() }

        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 18.dp, bottom = 34.dp),
        ) {
            when (page) {
                SettingsPage.ROOT -> {
                    SettingsRootHeader(onClose = onDismiss)
                    GroupCard {
                        GroupNavRow(
                            icon = NotesIcons.Palette,
                            title = "Appearance",
                            onClick = { page = SettingsPage.APPEARANCE },
                        )
                        GroupDivider(startPaddingDp = 44)
                        GroupNavRow(
                            icon = NotesIcons.PenLine,
                            title = "Editor",
                            onClick = { page = SettingsPage.WRITING },
                        )
                    }
                    GroupCard {
                        GroupNavRow(
                            icon = NotesIcons.ShieldCheck,
                            title = "Privacy & Security",
                            onClick = { page = SettingsPage.SECURITY },
                        )
                        GroupDivider(startPaddingDp = 44)
                        GroupNavRow(
                            icon = NotesIcons.Database,
                            title = "Data Management",
                            onClick = { page = SettingsPage.DATA },
                        )
                        GroupDivider(startPaddingDp = 44)
                        GroupNavRow(
                            icon = NotesIcons.Wrench,
                            title = "Sync & Diagnostics",
                            trailingText = if (issues.isNotEmpty()) "${issues.size}" else null,
                            onClick = { page = SettingsPage.ADVANCED },
                        )
                    }
                }

                SettingsPage.APPEARANCE -> {
                    SettingsSubHeader(title = "Appearance", onBack = navigateBack, onClose = onDismiss)
                    AppearanceSubPage(
                        isSignedIn = isSignedIn,
                        themePreset = themePreset,
                        appearanceMode = appearanceMode,
                        themeScopeAllDevices = themeScopeAllDevices,
                        midnightAutoEnabled = midnightAutoEnabled,
                        midnightHeaderIconEnabled = midnightHeaderIconEnabled,
                        onSelectThemePreset = onSelectThemePreset,
                        onSelectAppearanceMode = onSelectAppearanceMode,
                        onSelectThemeScopeAllDevices = onSelectThemeScopeAllDevices,
                        onToggleMidnightAuto = onToggleMidnightAuto,
                        onToggleMidnightHeaderIcon = onToggleMidnightHeaderIcon,
                    )
                }

                SettingsPage.WRITING -> {
                    val context = LocalContext.current
                    val preferences = remember(context) { com.adawoodjee.notes.poc.ui.theme.UiPreferences(context) }
                    var showDate by remember { mutableStateOf(preferences.showEditDate) }
                    var linkStyle by remember { mutableStateOf(preferences.linkStyle) }
                    SettingsSubHeader(title = "Editor", onBack = navigateBack, onClose = onDismiss)
                    GroupCard {
                        ToggleRow(
                            title = "Paragraph spacing",
                            subtitle = "Add space after headings and lists.",
                            checked = blockSpacingEnabled,
                            onCheckedChange = onToggleBlockSpacing,
                        )
                        ToggleRow(
                            title = context.getString(R.string.editor_show_date),
                            subtitle = context.getString(R.string.editor_show_date_hint),
                            checked = showDate,
                            onCheckedChange = { showDate = it; preferences.showEditDate = it },
                        )
                        ChoiceRow(
                            title = stringResource(R.string.link_default),
                            subtitle = stringResource(R.string.link_preview_info),
                            options = LinkStyle.entries,
                            selected = linkStyle,
                            label = { context.getString(it.label) },
                        ) {
                            preferences.linkStyle = it
                            linkStyle = it
                        }
                        var timeout by remember { mutableStateOf(preferences.silenceTimeout) }
                        val locale = LocalConfiguration.current.locales[0]
                        val format = remember(locale) { MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE) }
                        ChoiceRow(
                            title = stringResource(R.string.voice_silence_timeout),
                            subtitle = stringResource(R.string.voice_silence_hint),
                            options = SilenceTimeout.entries,
                            selected = timeout,
                            label = {
                                val duration = if (it.seconds < 60) Measure(it.seconds, MeasureUnit.SECOND)
                                    else Measure(it.seconds / 60, MeasureUnit.MINUTE)
                                format.formatMeasures(duration)
                            },
                        ) {
                            preferences.silenceTimeout = it
                            timeout = it
                        }
                    }
                }

                SettingsPage.SECURITY -> {
                    SettingsSubHeader(title = "Privacy & Security", onBack = navigateBack, onClose = onDismiss)
                    SecuritySubPage(
                        lockEnabled = lockEnabled,
                        lockAfterMs = lockAfterMs,
                        biometricAvailable = biometricAvailable,
                        hasPin = hasPin,
                        onToggleLockEnabled = { enable ->
                            if (enable && !biometricAvailable && !hasPin) {
                                showPinSetup = true
                            } else {
                                onToggleLockEnabled(enable)
                            }
                        },
                        onSelectLockAfterMs = onSelectLockAfterMs,
                        onOpenPinSetup = { showPinSetup = true },
                        onRemovePin = onRemovePin,
                    )
                }

                SettingsPage.DATA -> {
                    SettingsSubHeader(title = "Data Management", onBack = navigateBack, onClose = onDismiss)
                    GroupCard {
                        GroupNavRow(
                            icon = NotesIcons.Upload,
                            title = "Export",
                            subtitle = "Save notes as a Markdown ZIP",
                            onClick = { page = SettingsPage.EXPORT },
                        )
                        GroupDivider(startPaddingDp = 44)
                        GroupNavRow(
                            icon = NotesIcons.Download,
                            title = "Import",
                            subtitle = "Open a Markdown ZIP",
                            onClick = { page = SettingsPage.IMPORT },
                        )
                    }
                    Text(
                        text = "This happens on your device. Nothing is sent anywhere.",
                        fontSize = 12.sp,
                        color = colors.mutedForeground,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                    GroupCard {
                        GroupNavRow(
                            icon = NotesIcons.ChartNoAxesColumn,
                            title = "Weekly counts",
                            trailingText = if (weeklyCounts.enabled) "On" else "Off",
                            onClick = { page = SettingsPage.COUNTS },
                        )
                    }
                    if (isSignedIn) {
                        GroupCard {
                            GroupNavRow(
                                icon = NotesIcons.UserX,
                                iconTint = colors.destructive,
                                title = "Delete account",
                                titleColor = colors.destructive,
                                onClick = { page = SettingsPage.DELETE_ACCOUNT },
                            )
                        }
                        Text(
                            text = "Erases this account and everything in it after 30 days. You can cancel until then.",
                            fontSize = 12.sp,
                            color = colors.mutedForeground,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        )
                    }
                }

                SettingsPage.EXPORT -> {
                    SettingsSubHeader(title = "Export", onBack = navigateBack, onClose = onDismiss)
                    ExportSubPage(
                        folders = folders,
                        dataMessage = dataMessage,
                        busy = busy,
                        onExportZip = onExportZip,
                    )
                }

                SettingsPage.IMPORT -> {
                    SettingsSubHeader(title = "Import", onBack = navigateBack, onClose = onDismiss)
                    ImportSubPage(
                        dataMessage = dataMessage,
                        busy = busy,
                        onImportZip = onImportZip,
                    )
                }

                SettingsPage.COUNTS -> {
                    SettingsSubHeader(title = "Weekly counts", onBack = navigateBack, onClose = onDismiss)
                    WeeklyCountsSubPage(
                        state = weeklyCounts,
                        onToggle = onToggleWeeklyCounts,
                    )
                }

                SettingsPage.DELETE_ACCOUNT -> {
                    SettingsSubHeader(title = "Delete account", onBack = navigateBack, onClose = onDismiss)
                    DeleteAccountSubPage(
                        busy = busy,
                        errorMessage = deleteError,
                        onExportFirst = { page = SettingsPage.EXPORT },
                        onConfirmDelete = onRequestAccountDeletion,
                    )
                }

                SettingsPage.ADVANCED -> {
                    SettingsSubHeader(title = "Sync & Diagnostics", onBack = navigateBack, onClose = onDismiss)
                    AdvancedSubPage(
                        issues = issues,
                        showSyncNotices = showSyncNotices,
                        busy = busy,
                        onToggleShowSyncNotices = onToggleShowSyncNotices,
                        onClearIssues = onClearIssues,
                        onCreateStressNote = onCreateStressNote,
                    )
                }
            }
        }
    }

    if (showPinSetup) {
        PinSetupDialog(
            onSavePin = { pin ->
                showPinSetup = false
                onSavePin(pin)
            },
            onDismiss = { showPinSetup = false },
        )
    }
}

@Composable
private fun SettingsRootHeader(onClose: () -> Unit) {
    val colors = NotesThemeTokens.colors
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
            if (BuildConfig.IS_DEV_STACK) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.muted)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Dev",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.mutedForeground,
                    )
                }
            }
        }
        ChromeCircleButton(
            label = "Close settings",
            icon = NotesIcons.Close,
            surfaceSize = 34.dp,
            circleSize = 32.dp,
            onClick = onClose,
        )
    }
}

@Composable
internal fun SettingsSubHeader(
    title: String,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        ChromeCircleButton(
            label = "Back",
            icon = NotesIcons.ChevronLeft,
            surfaceSize = 34.dp,
            circleSize = 32.dp,
            onClick = onBack,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = colors.foreground,
            modifier = Modifier.weight(1f),
        )
        ChromeCircleButton(
            label = "Close",
            icon = NotesIcons.Close,
            surfaceSize = 34.dp,
            circleSize = 32.dp,
            onClick = onClose,
        )
    }
}

@Composable
private fun AppearanceSubPage(
    isSignedIn: Boolean,
    themePreset: ThemePreset,
    appearanceMode: AppearanceMode,
    themeScopeAllDevices: Boolean,
    midnightAutoEnabled: Boolean,
    midnightHeaderIconEnabled: Boolean,
    onSelectThemePreset: (ThemePreset) -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onSelectThemeScopeAllDevices: (Boolean) -> Unit,
    onToggleMidnightAuto: (Boolean) -> Unit,
    onToggleMidnightHeaderIcon: (Boolean) -> Unit,
) {
    val colors = NotesThemeTokens.colors
    GroupCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Text("Mode", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colors.foreground)
            SegmentedControl(
                options = AppearanceMode.entries.map { it.label to it },
                selected = appearanceMode,
                onSelect = onSelectAppearanceMode,
            )
        }
    }

    GroupCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Text("Theme", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colors.foreground)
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
            if (isSignedIn) {
                val scopeAvailable = themePreset != ThemePreset.MIDNIGHT
                val scopeAlpha by animateFloatAsState(
                    targetValue = if (scopeAvailable) 1f else 0.38f,
                    animationSpec = tween(durationMillis = if (NotesThemeTokens.reduceMotion) 0 else 220),
                    label = "scopeAlpha",
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Apply to",
                    fontSize = 12.5.sp,
                    color = colors.mutedForeground,
                    modifier = Modifier.alpha(scopeAlpha),
                )
                SegmentedControl(
                    options = listOf("Mobile" to false, "All devices" to true),
                    selected = themeScopeAllDevices,
                    onSelect = onSelectThemeScopeAllDevices,
                    enabled = scopeAvailable,
                )
            }
        }
    }
    if (isSignedIn) {
        Text(
            text = "Themes sync; Midnight stays on this device.",
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = colors.mutedForeground,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
    }

    SectionLabel("Midnight")
    GroupCard {
        ToggleRow(
            title = "Auto Midnight",
            subtitle = "Turn on 9 PM – 6 AM, then restore your theme.",
            checked = midnightAutoEnabled,
            onCheckedChange = onToggleMidnightAuto,
        )
        GroupDivider()
        ToggleRow(
            title = "Night header icon",
            subtitle = "Quietly suggest Midnight in the header (9 PM – 6 AM).",
            checked = midnightHeaderIconEnabled,
            onCheckedChange = onToggleMidnightHeaderIcon,
        )
    }
}

@Composable
private fun SecuritySubPage(
    lockEnabled: Boolean,
    lockAfterMs: Long,
    biometricAvailable: Boolean,
    hasPin: Boolean,
    onToggleLockEnabled: (Boolean) -> Unit,
    onSelectLockAfterMs: (Long) -> Unit,
    onOpenPinSetup: () -> Unit,
    onRemovePin: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    SectionLabel("Lock")
    GroupCard {
        ToggleRow(
            title = "Require unlock",
            subtitle = when {
                biometricAvailable && hasPin -> "Unlocks with biometric, device lock, or app PIN."
                biometricAvailable -> "Unlocks with biometric or device lock."
                hasPin -> "Unlocks with your app PIN."
                else -> "Set a device lock or create an app PIN below."
            },
            checked = lockEnabled,
            onCheckedChange = onToggleLockEnabled,
        )
        if (lockEnabled) {
            GroupDivider()
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
            ) {
                Text("Lock Time", fontSize = 14.sp, color = colors.foreground)
                SegmentedControl(
                    options = LOCK_TIMEOUT_OPTIONS,
                    selected = lockAfterMs,
                    onSelect = onSelectLockAfterMs,
                )
            }
        }
        GroupDivider()
        GroupNavRow(
            icon = NotesIcons.Lock,
            title = if (hasPin) "Change app PIN" else "Set app PIN",
            subtitle = if (hasPin) "4–6 digit fallback PIN enabled" else "Optional 4–6 digit fallback",
            onClick = onOpenPinSetup,
        )
        if (hasPin) {
            GroupDivider(startPaddingDp = 44)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRemovePin)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "Remove app PIN",
                    fontSize = 14.5.sp,
                    color = colors.destructive,
                )
            }
        }
    }

    SectionLabel("Encryption")
    GroupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = NotesIcons.ShieldCheck,
                contentDescription = null,
                tint = colors.tint,
                modifier = Modifier.size(18.dp),
            )
            Text("End-to-end encryption", fontSize = 15.sp, color = colors.foreground, modifier = Modifier.weight(1f))
            Text("On", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = colors.mutedForeground)
        }
    }
    Text(
        text = "Only your devices can read your notes. We can't. Local storage is encrypted with SQLCipher and Android Keystore.",
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = colors.mutedForeground,
        modifier = Modifier.padding(horizontal = 14.dp),
    )
}

@Composable
private fun ExportSubPage(
    folders: List<FolderItem>,
    dataMessage: String?,
    busy: Boolean,
    onExportZip: (scopeKind: String, folderId: String?) -> Unit,
) {
    val colors = NotesThemeTokens.colors
    var mode by remember { mutableStateOf("everything") }
    var chosenFolderId by remember { mutableStateOf<String?>(null) }

    Text(
        text = "Makes a .zip of your notes as Markdown files, in folders that mirror yours. Markdown opens in almost any notes app or text editor.",
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        color = colors.mutedForeground,
    )
    Text(
        text = "The zip is not encrypted — anyone who has the file can read what's in it. Keep it somewhere safe.",
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        color = colors.foreground,
    )

    if (!dataMessage.isNullOrBlank()) {
        StatusBanner(text = dataMessage)
    }

    GroupCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Text("Notes", fontSize = 14.sp, color = colors.foreground)
            SegmentedControl(
                options = listOf("Everything" to "everything", "Choose" to "choose"),
                selected = mode,
                onSelect = { mode = it },
                enabled = !busy,
            )
        }
    }

    if (mode == "choose") {
        SectionLabel("Export from")
        GroupCard {
            val readableFolders = remember(folders) { folders.filter { !it.decryptFailed } }
            SelectRow(
                label = "All Notes",
                selected = chosenFolderId == null,
                onClick = { if (!busy) chosenFolderId = null },
            )
            for (folder in readableFolders) {
                GroupDivider()
                SelectRow(
                    label = "${"    ".repeat(folder.depth)}${folder.name}",
                    selected = chosenFolderId == folder.id,
                    onClick = { if (!busy) chosenFolderId = folder.id },
                )
            }
        }
    }

    SoftPillButton(
        label = if (busy) "Working…" else "Export",
        enabled = !busy,
        fillWidth = true,
        onClick = {
            val scopeKind = when {
                mode == "everything" -> "everything"
                chosenFolderId == null -> "allNotes"
                else -> "folder"
            }
            onExportZip(scopeKind, chosenFolderId)
        },
    )
}

@Composable
private fun ImportSubPage(
    dataMessage: String?,
    busy: Boolean,
    onImportZip: (intoNewFolder: Boolean) -> Unit,
) {
    val colors = NotesThemeTokens.colors
    var intoNewFolder by remember { mutableStateOf(false) }

    Text(
        text = "Choose a .zip of Markdown or plain text files, from this app or another.",
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        color = colors.mutedForeground,
    )

    if (!dataMessage.isNullOrBlank()) {
        StatusBanner(text = dataMessage)
    }

    GroupCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Text("Put notes in", fontSize = 14.sp, color = colors.foreground)
            SegmentedControl(
                options = listOf("All Notes" to false, "Imported Notes" to true),
                selected = intoNewFolder,
                onSelect = { intoNewFolder = it },
                enabled = !busy,
            )
        }
    }
    Text(
        text = if (intoNewFolder) {
            "Everything goes inside an \"Imported Notes\" folder."
        } else {
            "The zip's folders sit alongside yours at the top level."
        },
        fontSize = 12.sp,
        color = colors.mutedForeground,
        modifier = Modifier.padding(horizontal = 14.dp),
    )

    SoftPillButton(
        label = if (busy) "Working…" else "Choose a .zip…",
        enabled = !busy,
        fillWidth = true,
        onClick = { onImportZip(intoNewFolder) },
    )
}

@Composable
private fun WeeklyCountsSubPage(
    state: WeeklyCountsUiState,
    onToggle: (Boolean) -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Text(
        text = "Anonymous weekly ranges kept on this device: no account ID, no note text, no titles. Turning this off erases the diary immediately.",
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = colors.mutedForeground,
    )
    GroupCard {
        ToggleRow(
            title = "Keep weekly counts",
            subtitle = "Counts days opened, rough time spent, and which features were used.",
            checked = state.enabled,
            onCheckedChange = onToggle,
        )
    }
    if (state.enabled) {
        SectionLabel("This week (local only)")
        GroupCard {
            InfoPairRow("Days opened", state.days ?: "0 of 7")
            GroupDivider()
            InfoPairRow("Time spent", state.time ?: "Under a minute")
            GroupDivider()
            InfoPairRow("Features used", state.used ?: "Nothing yet")
        }
    }
}

@Composable
private fun DeleteAccountSubPage(
    busy: Boolean,
    errorMessage: String?,
    onExportFirst: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    var typed by remember { mutableStateOf("") }
    val armed = typed.trim() == "DELETE"

    Text(
        text = "This erases every note, folder and setting, on our servers and all your devices.",
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        color = colors.foreground,
    )
    Text(
        text = "You have 30 days to cancel. Until then, syncing stops and your notes stay encrypted on your devices. After that, it can't be undone.",
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = colors.mutedForeground,
    )

    GroupCard {
        GroupNavRow(
            icon = NotesIcons.Upload,
            title = "Export your notes first",
            onClick = onExportFirst,
        )
    }

    Text(
        text = "Type DELETE to confirm",
        fontSize = 13.sp,
        color = colors.mutedForeground,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
    PillInput(
        value = typed,
        onValueChange = { typed = it.uppercase() },
        placeholder = "DELETE",
        enabled = !busy,
    )
    if (!errorMessage.isNullOrBlank()) {
        Text(
            text = errorMessage,
            fontSize = 13.sp,
            color = colors.destructive,
        )
    }
    SoftPillButton(
        label = if (busy) "Working…" else "Delete account",
        destructive = true,
        enabled = armed && !busy,
        fillWidth = true,
        onClick = onConfirmDelete,
    )
}

@Composable
private fun AdvancedSubPage(
    issues: List<SyncIssueEntity>,
    showSyncNotices: Boolean,
    busy: Boolean,
    onToggleShowSyncNotices: (Boolean) -> Unit,
    onClearIssues: () -> Unit,
    onCreateStressNote: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val grouped = remember(issues) { groupSyncIssues(issues) }

    SectionLabel("Issues")
    GroupCard {
        if (issues.isEmpty()) {
            Text(
                text = "No sync issues",
                fontSize = 15.sp,
                color = colors.mutedForeground,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            )
        } else {
            grouped.forEachIndexed { index, (groupTitle, groupItems) ->
                if (index > 0) GroupDivider()
                IssueGroupRow(title = groupTitle, items = groupItems)
            }
        }
    }

    if (issues.isNotEmpty()) {
        SoftPillButton(
            label = "Clear",
            neutral = true,
            fillWidth = true,
            onClick = onClearIssues,
        )
    }

    GroupCard {
        ToggleRow(
            title = "Sync notices",
            subtitle = "Persistent issues always appear.",
            singleLine = true,
            checked = showSyncNotices,
            onCheckedChange = onToggleShowSyncNotices,
        )
    }

    if (BuildConfig.IS_DEV_STACK) {
        GroupCard {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(14.dp),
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

@Composable
private fun IssueGroupRow(title: String, items: List<SyncIssueEntity>) {
    val colors = NotesThemeTokens.colors
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(text = title, fontSize = 15.sp, color = colors.mutedForeground, maxLines = 1, modifier = Modifier.weight(1f))
            Text(
                text = "${items.size}",
                fontSize = 14.sp,
                color = colors.mutedForeground,
                modifier = Modifier.padding(end = 6.dp),
            )
            Icon(
                imageVector = if (expanded) NotesIcons.ChevronDown else NotesIcons.ChevronRight,
                contentDescription = null,
                tint = colors.mutedForeground,
                modifier = Modifier.size(16.dp),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
            ) {
                for (issue in items) {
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
                            text = issue.message.trim().replace(Regex("\\s+"), " "),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = colors.mutedForeground,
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
}

private fun groupSyncIssues(issues: List<SyncIssueEntity>): List<Pair<String, List<SyncIssueEntity>>> {
    val buckets = LinkedHashMap<String, MutableList<SyncIssueEntity>>()
    for (issue in issues) {
        val label = when {
            issue.message.contains("decrypt", ignoreCase = true) -> "Unreadable items"
            issue.message.contains("merged", ignoreCase = true) ||
                issue.message.contains("combined", ignoreCase = true) ||
                issue.message.contains("two devices", ignoreCase = true) -> "Merge conflicts"
            issue.key.startsWith("folder:") -> "Folder sync"
            issue.key.startsWith("note:") -> "Note sync"
            else -> "Sync"
        }
        buckets.getOrPut(label) { mutableListOf() }.add(issue)
    }
    return buckets.entries.map { it.key to it.value }
}

@Composable
private fun <T> ChoiceRow(
    title: String,
    subtitle: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    val colors = NotesThemeTokens.colors
    var expanded by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
            .clickable(role = Role.DropdownList, onClickLabel = stringResource(R.string.editor_show_choices)) {
                expanded = true
            }
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Column(Modifier.weight(3f)) {
            Text(title, fontSize = 15.sp, color = colors.foreground)
            Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = colors.mutedForeground)
        }
        Box(Modifier.weight(2f), contentAlignment = Alignment.CenterEnd) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label(selected), Modifier.weight(1f, fill = false), fontSize = 14.sp,
                    color = colors.foreground, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                Icon(NotesIcons.ChevronDown, null, Modifier.size(16.dp), tint = colors.mutedForeground)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = RoundedCornerShape(16.dp),
                containerColor = colors.popover,
            ) {
                for (option in options) {
                    DropdownMenuItem(
                        text = { Text(label(option), color = colors.popoverForeground) },
                        trailingIcon = {
                            if (option == selected) {
                                Icon(NotesIcons.Check, null, Modifier.size(18.dp), tint = colors.popoverForeground)
                            }
                        },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    singleLine: Boolean = false,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = colors.foreground)
            Text(
                text = subtitle,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = colors.mutedForeground,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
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

@Composable
private fun <T> SegmentedControl(
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    val colors = NotesThemeTokens.colors
    val contentAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.38f,
        animationSpec = tween(durationMillis = if (NotesThemeTokens.reduceMotion) 0 else 220),
        label = "segmentedAlpha",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(contentAlpha)
            .clip(RoundedCornerShape(999.dp))
            .background(colors.secondary)
            .border(0.5.dp, colors.border, RoundedCornerShape(999.dp))
            .padding(3.dp),
    ) {
        for ((label, value) in options) {
            val isSelected = value == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isSelected) colors.card else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(value) }
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) colors.foreground else colors.mutedForeground,
                )
            }
        }
    }
}

@Composable
private fun SelectRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            color = colors.foreground,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = NotesIcons.Check,
                contentDescription = "Selected",
                tint = colors.tint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun InfoPairRow(label: String, value: String) {
    val colors = NotesThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, fontSize = 14.5.sp, color = colors.foreground, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.5.sp, color = colors.mutedForeground)
    }
}

@Composable
internal fun StatusBanner(text: String, compact: Boolean = false) {
    val colors = NotesThemeTokens.colors
    Text(
        text = text,
        fontSize = 13.sp,
        color = if (compact) colors.mutedForeground else colors.tint,
        maxLines = if (compact) 1 else Int.MAX_VALUE,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (compact) colors.secondary else colors.tintFill.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

/**
 * Standalone About sheet opened directly from the list menu's version row (`Notes ... Beta`).
 * Displays the official smile brand PNG and closes straight back to where you were.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutSheet(
    onDismiss: () -> Unit,
) {
    val colors = NotesThemeTokens.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val logoRes = if (colors.isDark) R.drawable.smile_dark else R.drawable.smile_light
    var showChangelog by remember { mutableStateOf(false) }

    BackHandler(enabled = showChangelog) { showChangelog = false }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = colors.popover,
        contentColor = colors.popoverForeground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        if (showChangelog) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 18.dp, bottom = 34.dp),
            ) {
                SettingsSubHeader(
                    title = "Changelog",
                    onBack = { showChangelog = false },
                    onClose = onDismiss,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    val latestEntry = ChangelogEntry(
                        version = "0.6.1",
                        items = listOf(stringResource(R.string.about_changelog_0_6_1)),
                    )
                    for (entry in listOf(latestEntry) + APP_CHANGELOG) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = entry.version,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.foreground,
                            )
                            for (item in entry.items) {
                                Text(
                                    text = "· $item",
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = colors.mutedForeground,
                                )
                            }
                        }
                    }
                }
            }
            return@ModalBottomSheet
        }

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
                Image(
                    painter = painterResource(logoRes),
                    contentDescription = "Notes",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(96.dp)
                        .height(40.dp),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "Notes",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.foreground,
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        Box(
                            modifier = Modifier
                                .padding(start = 8.dp)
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
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME}",
                    fontSize = 13.sp,
                    color = colors.mutedForeground,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showChangelog = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "A calm place to think in the AI age. Free & open source.",
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = colors.foreground,
                    textAlign = TextAlign.Center,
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

internal data class ChangelogEntry(
    val version: String,
    val items: List<String>,
)

internal val APP_CHANGELOG: List<ChangelogEntry> = listOf(
    ChangelogEntry(
        version = "0.6.0",
        items = listOf(
            "Rebuilt in native Kotlin and Jetpack Compose for instant launch and smooth long-note editing",
            "Auto Midnight schedule (9 PM – 6 AM) with smooth transitions and quiet night header icon",
            "Tap links to open, copy, edit, or remove; swipe lines to indent or switch layout",
            "Reopen last note on launch, Find & Replace, folders, archive export, and full E2EE sync",
        ),
    ),
    ChangelogEntry(
        version = "0.6.0-dev25",
        items = listOf(
            "Auto Midnight schedule (9 PM – 6 AM) with automatic theme restore",
            "Quiet night moon icon in the header, both toggleable in Appearance",
        ),
    ),
    ChangelogEntry(
        version = "0.6.0-dev24",
        items = listOf(
            "Auto-remove or resize heading spacing when formatting changes",
            "Centered rounded background pills for inline monospace",
            "Quiet changelog in About when tapping the version number",
        ),
    ),
    ChangelogEntry(
        version = "0.6.0-dev23",
        items = listOf(
            "Smooth color and brightness transition for Midnight mode",
            "Dim unavailable theme scope options without shifting layout",
        ),
    ),
    ChangelogEntry(
        version = "0.6.0-dev22",
        items = listOf(
            "Swipe right or left on list items to indent and outdent",
            "Swipe on non-bullet lines to switch block layout",
        ),
    ),
    ChangelogEntry(
        version = "0.6.0-dev21",
        items = listOf(
            "Tap links to open, copy, edit, or remove",
        ),
    ),
    ChangelogEntry(
        version = "0.6.0-dev20",
        items = listOf(
            "Reopen last note on launch",
            "Focus editor on new note and Find field on search",
            "Subtle loading spinner under the smile on slow loads",
        ),
    ),
)
