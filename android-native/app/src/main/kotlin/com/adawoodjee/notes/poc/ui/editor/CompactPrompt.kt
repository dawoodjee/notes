package com.adawoodjee.notes.poc.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens

@Composable
internal fun CompactPrompt(onDismiss: () -> Unit, radius: androidx.compose.ui.unit.Dp = FormatMetrics.PillHeight / 2, content: @Composable () -> Unit) {
    val colors = NotesThemeTokens.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        androidx.compose.runtime.SideEffect { window?.setDimAmount(.12f) }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.matchParentSize().clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClick = onDismiss,
            ))
            Surface(modifier = Modifier.safeDrawingPadding().imePadding()
                .padding(horizontal = FormatMetrics.PillSide, vertical = FormatMetrics.PillAboveKeyboard)
                .widthIn(max = 480.dp).fillMaxWidth(),
                shape = RoundedCornerShape(radius),
                border = BorderStroke(1.dp, colors.border),
                color = colors.background, contentColor = colors.foreground,
                content = content)
        }
    }
}
