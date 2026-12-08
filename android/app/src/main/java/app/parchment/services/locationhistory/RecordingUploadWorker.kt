package app.parchment.services.locationhistory

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.parchment.ParchmentApp
import java.time.Duration
import java.time.Instant

/** A one-time expedited flush of the upload queue once there's a network, for batches made while the app is in the background. */
class RecordingUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as ParchmentApp).container.locationRecordingStore.flushInBackground()
        return Result.success()
    }

    companion object {
        private const val NAME = "location-history-upload"

        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<RecordingUploadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}

/** Ends a timed pause at its time; WorkManager's one-time request has no 15-minute floor. */
class RecordingResumeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as ParchmentApp).container.locationRecordingStore.reapply()
        return Result.success()
    }

    companion object {
        private const val NAME = "location-history-resume"

        fun schedule(context: Context, at: Instant?) {
            val work = WorkManager.getInstance(context)
            if (at == null) return run { work.cancelUniqueWork(NAME) }
            val delay = Duration.between(Instant.now(), at).coerceAtLeast(Duration.ZERO)
            work.enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RecordingResumeWorker>().setInitialDelay(delay).build())
        }
    }
}
