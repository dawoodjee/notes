package com.adawoodjee.notes.poc.ui.voice

import androidx.compose.material3.AlertDialog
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.voice_model_title)) },
        text = { Text(status) },
        confirmButton = {
            when {
                ready -> TextButton(onClick = onStart) { Text(stringResource(R.string.voice_start)) }
                running -> TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_hide)) }
                else -> TextButton(onClick = { VoiceModels.enqueue(context) }) {
                    Text(stringResource(R.string.voice_download))
                }
            }
        },
        dismissButton = {
            if (!ready && android.os.Build.VERSION.SDK_INT >= 31) {
                TextButton(onClick = onStart) { Text(stringResource(R.string.voice_android)) }
            }
        },
    )
}
