package app.parchment.services.offline

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.parchment.ParchmentApp
import app.parchment.types.OfflineRegionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample

/**
 * Keeps an area downloading after the app leaves the foreground: a `dataSync` foreground worker that starts the
 * area's packs and packages and returns once it is ready, failed, paused or deleted. Stopped early (constraints lost,
 * the Task Manager, Android 15's time limit), the area keeps `downloading` and resumes when the worker reruns or
 * at the next foreground.
 */
class OfflineDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val area = inputData.getString(KEY_AREA) ?: return Result.success()
        val store = (applicationContext as ParchmentApp).container.offlineStore
        store.start()
        store.awaitReady()
        val start = store.region(area) ?: return Result.success()
        if (start.status != OfflineRegionStatus.Downloading) return Result.success()
        setForeground(foregroundInfo(area, start.name, store.percent(start)))
        return try {
            store.runInBackground(area)
            store.progressOf(area)
                .distinctUntilChanged()
                .sample(NOTIFICATION_INTERVAL_MS)
                .onEach { current -> current?.takeIf { it.first.status == OfflineRegionStatus.Downloading }?.let { (region, percent) -> setForeground(foregroundInfo(area, region.name, percent)) } }
                .first { it == null || it.first.status != OfflineRegionStatus.Downloading }
            Result.success()
        } catch (e: CancellationException) {
            store.suspendInBackground(area)
            throw e
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val area = inputData.getString(KEY_AREA).orEmpty()
        val store = (applicationContext as ParchmentApp).container.offlineStore
        val region = store.region(area)
        return foregroundInfo(area, region?.name.orEmpty(), region?.let(store::percent) ?: 0)
    }

    private fun foregroundInfo(area: String, name: String, percent: Int) = ForegroundInfo(
        OfflineNotifications.id(area),
        OfflineNotifications.build(applicationContext, area, name, percent),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    companion object {
        private const val KEY_AREA = "area"
        private const val NOTIFICATION_INTERVAL_MS = 1_000L

        private fun name(area: String) = "offline-area-$area"

        /** [replace] on Edit and Update, so a running worker picks up the new packs. */
        fun enqueue(context: Context, area: String, replace: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<OfflineDownloadWorker>()
                .setInputData(workDataOf(KEY_AREA to area))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(name(area), if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context, area: String) {
            WorkManager.getInstance(context).cancelUniqueWork(name(area))
        }
    }
}
