package com.adawoodjee.notes.poc.ui.voice

import androidx.compose.foundation.layout.*
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.adawoodjee.notes.poc.ui.editor.CompactPrompt
import com.adawoodjee.notes.poc.ui.theme.NotesThemeTokens
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.work.WorkInfo
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.poc.voice.VoiceModels

@Composable
internal fun ModelDialog(onDismiss: () -> Unit, onStart: () -> Unit) {
    val context = LocalContext.current
    val info by remember(context) { VoiceModels.observe(context) }.collectAsState(initial = null)
    val state = info?.state
    val ready = VoiceModels.ready(context)
    val running = state != null && !state.isFinished && !ready
    val percent = info?.progress?.getInt(VoiceModels.PERCENT, -1)?.takeIf { it >= 0 }
        ?: VoiceModels.partialPercent(context)
    val status = when {
        ready -> stringResource(R.string.voice_model_done)
        state == WorkInfo.State.RUNNING -> stringResource(R.string.voice_model_loading, percent)
        running -> stringResource(R.string.voice_model_wait, percent)
        info?.outputData?.getString(VoiceModels.ERROR) in listOf("space", "storage") ->
            stringResource(R.string.voice_model_space)
        state == WorkInfo.State.FAILED -> stringResource(R.string.voice_model_retry)
        else -> stringResource(R.string.voice_model_size)
    }
    val colors = NotesThemeTokens.colors
    CompactPrompt(onDismiss) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.voice_model_title), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(status, fontSize = 12.sp, lineHeight = 16.sp, color = colors.mutedForeground)
            }
            VerticalDivider(Modifier.height(22.dp), color = colors.border)
            TextButton(onClick = {
                when {
                    ready -> onStart()
                    running -> onDismiss()
                    else -> VoiceModels.enqueue(context)
                }
            }) {
                Text(stringResource(when {
                    ready -> R.string.voice_start
                    running -> R.string.voice_hide
                    else -> R.string.voice_download
                }), color = colors.foreground)
            }
        }
    }
}
