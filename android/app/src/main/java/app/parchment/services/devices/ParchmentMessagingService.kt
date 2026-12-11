package app.parchment.services.devices

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.parchment.ParchmentApp
import app.parchment.services.locationhistory.BackgroundLocationService
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * FCM's data messages (20h-b): `locate` wakes the device for one fix, `look` posts "{name} checked your location", and
 * `shares` restarts sharing after a share was turned on elsewhere. Payloads carry only a request id.
 */
class ParchmentMessagingService : FirebaseMessagingService() {
    private val container get() = (application as ParchmentApp).container
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onNewToken(token: String) {
        scope.launch { container.refreshPush() }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val requestId = message.data["r"]
        when (message.data["t"]) {
            "locate" -> requestId?.let { locate(it, message.priority == RemoteMessage.PRIORITY_HIGH) }
            "look" -> requestId?.let { scope.launch { container.showLook(it) } }
            "shares" -> scope.launch { container.locationSharingStore.resumeInBackground() }
        }
    }

    /**
     * The running sharing service answers itself. Otherwise a high-priority message may start a short `location`
     * service; a demoted one gets an expedited job, which usually answers from the cache.
     */
    private fun locate(requestId: String, high: Boolean) {
        if (high || BackgroundLocationService.sharing || BackgroundLocationService.recording) {
            if (BackgroundLocationService.locate(this, requestId)) return
        }
        LocateWorker.enqueue(this, requestId)
    }

    override fun onDestroy() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onDestroy()
    }
}

/** A demoted locate: one answer through WorkManager's expedited quota. */
class LocateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val requestId = inputData.getString(REQUEST_ID) ?: return Result.success()
        (applicationContext as ParchmentApp).container.locationRequestAnswerer.answer(requestId)
        return Result.success()
    }

    companion object {
        private const val REQUEST_ID = "requestId"

        fun enqueue(context: Context, requestId: String) {
            val work = OneTimeWorkRequestBuilder<LocateWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(workDataOf(REQUEST_ID to requestId))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("locate-$requestId", ExistingWorkPolicy.KEEP, work)
        }
    }
}
