package app.parchment.wear.services.offline

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.parchment.wear.MainActivity
import app.parchment.wear.container
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fetches saved areas on the charger and on an unmetered network (31l *Downloading*), holding a high-bandwidth
 * network while it runs and showing its progress in a notification.
 */
class PackDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = applicationContext.container
        setForeground(foreground(0))
        val outcome = withFastNetwork(applicationContext) {
            container.offlineDownloads.run { _, percent -> setForegroundAsync(foreground(percent)) }
        }
        return if (outcome == DownloadRun.Done) Result.success() else Result.retry()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(0)

    private fun foreground(percent: Int): ForegroundInfo {
        val t = applicationContext.container.translate
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, t("watch.offline.title"), NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            applicationContext, REQUEST_OPEN,
            Intent(applicationContext, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_OFFLINE).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(t("watch.offline.title"))
            .setContentText(t("watch.offline.downloading", mapOf("percent" to "$percent%")))
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val WORK = "offline-packs"
        private const val REFRESH = "offline-packs-refresh"
        private const val CHANNEL = "offline-maps"
        private const val NOTIFICATION_ID = 31_12
        private const val REQUEST_OPEN = 31_12

        /** Unmetered and charging unless a debug launch says otherwise (`--ez offline-any-network true`). */
        @Volatile var relaxed = false

        private fun constraints() = Constraints.Builder()
            .setRequiredNetworkType(if (relaxed) NetworkType.CONNECTED else NetworkType.UNMETERED)
            .setRequiresCharging(!relaxed)
            .build()

        /** Fetches whatever is pending as soon as the watch is on Wi-Fi and charging. */
        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
                .setConstraints(constraints())
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        /** A daily look for areas due a refresh, kept only while any area is saved. */
        fun keepFresh(context: Context, any: Boolean) {
            val work = WorkManager.getInstance(context)
            if (!any) {
                work.cancelUniqueWork(REFRESH)
                return
            }
            val request = PeriodicWorkRequestBuilder<PackDownloadWorker>(1, TimeUnit.DAYS).setConstraints(constraints()).build()
            work.enqueueUniquePeriodicWork(REFRESH, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
            WorkManager.getInstance(context).cancelUniqueWork(REFRESH)
        }
    }
}

/**
 * Runs [block] with the app bound to a Wi-Fi network asked for just for it, released afterwards (Google's network
 * guidance for bulk transfers): the engine's offline downloads take no socket factory. On the default network when
 * none is granted within 10 s.
 */
private suspend fun <T> withFastNetwork(context: Context, block: suspend () -> T): T {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val granted = CompletableDeferred<Network>()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            granted.complete(network)
        }
    }
    val request = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .build()
    val requested = runCatching { connectivity.requestNetwork(request, callback) }.isSuccess
    val network = if (requested) withTimeoutOrNull(NETWORK_WAIT_MS) { granted.await() } else null
    network?.let(connectivity::bindProcessToNetwork)
    return try {
        block()
    } finally {
        if (network != null) connectivity.bindProcessToNetwork(null)
        if (requested) runCatching { connectivity.unregisterNetworkCallback(callback) }
    }
}

private const val NETWORK_WAIT_MS = 10_000L
