package com.adawoodjee.notes.poc.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.adawoodjee.notes.data.images.ImagesWaiting
import com.adawoodjee.notes.poc.NotesApplication
import java.util.concurrent.TimeUnit

/**
 * Keeps the app alive until the pictures are sent and fetched. Apart from [SyncRetryWorker], as a few
 * photos can take minutes and the next change to a note must not wait for them.
 */
class ImageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? NotesApplication ?: return Result.failure()
        if (app.vault.getSession() == null || !app.vault.hasAdoptedAccountKey()) return Result.success()
        if (runAttemptCount > 0 || !app.imageSync.running) app.imageSync.start()
        app.imageSync.finish()
        return if (app.imageSync.waiting.value == ImagesWaiting.CONNECTION) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "notes_images"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<ImageWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(NAME)
        }
    }
}
