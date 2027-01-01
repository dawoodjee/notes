package com.adawoodjee.notes.poc.voice

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import okhttp3.Call
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object VoiceModels {
    const val PERCENT = "percent"
    const val ERROR = "error"

    private const val WORK_NAME = "tinyasr-en-es-it-pt-0b8ad96"
    private const val MODEL_NAME = "en-es-it-pt.tzf.gz"
    private const val REVISION = "0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239"

    internal const val SIZE = 32_201_841L
    internal const val SHA256 = "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20"
    internal const val URL =
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/$REVISION/models/$MODEL_NAME"

    /** Returns the final path. The file appears once the model has been verified and installed. */
    fun file(context: Context): File =
        File(context.noBackupFilesDir, "voice-models/$REVISION/$MODEL_NAME")

    fun ready(context: Context): Boolean = file(context).let { it.isFile && it.length() == SIZE }

    fun partialPercent(context: Context): Int {
        val archive = file(context)
        val bytes = File(archive.parentFile, archive.name + ".part").length()
        return (100L * bytes / SIZE).toInt().coerceIn(0, 99)
    }

    fun enqueue(context: Context) {
        val installed = file(context)
        if (installed.isFile && installed.length() == SIZE) return

        val request = OneTimeWorkRequestBuilder<VoiceModelWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    /** Running progress is in [WorkInfo.progress]. Terminal values are in [WorkInfo.outputData]. */
    fun observe(context: Context): Flow<WorkInfo?> =
        WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(WORK_NAME)
            .map { work -> work.firstOrNull { !it.state.isFinished } ?: work.firstOrNull() }
}

class VoiceModelWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    @Volatile private var activeCall: Call? = null

    override fun doWork(): Result = synchronized(downloadLock) {
        try {
            checkRunning()
            VoiceModelDownload(VoiceModels.URL, VoiceModels.SIZE, VoiceModels.SHA256)
                .install(
                    destination = VoiceModels.file(applicationContext),
                    execute = { request ->
                        val call = client.newCall(request)
                        activeCall = call
                        checkRunning()
                        call.execute()
                    },
                    checkRunning = ::checkRunning,
                    progress = { setProgressAsync(workDataOf(VoiceModels.PERCENT to it)) },
                )
            Result.success(workDataOf(VoiceModels.PERCENT to 100))
        } catch (error: VoiceModelDownload.Failure) {
            failed(error.code, error.retryable)
        } catch (_: IOException) {
            failed("io", retryable = true)
        } finally {
            activeCall = null
        }
    }

    override fun onStopped() {
        activeCall?.cancel()
        super.onStopped()
    }

    private fun checkRunning() {
        if (isStopped) throw IOException("Model download stopped")
    }

    private fun failed(code: String, retryable: Boolean): Result =
        if (retryable && (code == "io" || code == "http" || runAttemptCount < 5)) Result.retry()
        else Result.failure(workDataOf(VoiceModels.ERROR to code))

    private companion object {
        val downloadLock = Any()
        val client = OkHttpClient.Builder()
            .readTimeout(45, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
    }
}
