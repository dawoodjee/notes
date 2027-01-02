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
import com.adawoodjee.notes.data.sync.SyncStatus
import com.adawoodjee.notes.poc.NotesApplication
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Reliable background retry queue for offline/errored syncs.
 * Runs only when network connectivity is available, with exponential backoff.
 */
class SyncRetryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? NotesApplication ?: return Result.failure()
        val session = app.vault.getSession() ?: return Result.success()
        if (!app.vault.hasAdoptedAccountKey()) return Result.success()
        if (session.userId.isBlank()) return Result.success()

        return try {
            app.syncEngine.syncNow()
            ImageWorker.enqueue(app)
            when (app.syncEngine.syncStatus.value) {
                SyncStatus.Offline, is SyncStatus.Error -> Result.retry()
                else -> Result.success()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "notes_sync_retry"

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SyncRetryWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            ImageWorker.cancel(context)
        }
    }
}
