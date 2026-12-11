package app.parchment.services.devices

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.parchment.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The FCM token and what it can answer (20h-b). Firebase starts only when the build has `google-services.json`;
 * without it push stays off and every request to this device answers `unavailable`.
 */
class PushRegistration(private val context: Context, private val service: DevicesService) {
    val enabled get() = BuildConfig.FCM_APP_ID.isNotEmpty()

    /** On every launch, on a new token and whenever a permission changes. True when `locate` was registered. */
    suspend fun refresh(server: String): Boolean {
        if (!start()) return false
        val token = token() ?: return false
        val locate = canLocate()
        return try {
            service.setPushToken(server, DevicesService.PushToken("fcm", token, if (locate) listOf("locate") else emptyList()))
            locate
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /**
     * `locate` needs background location, and notifications on, since FCM demotes high-priority messages for an app
     * whose notifications are off.
     */
    fun canLocate() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun start(): Boolean {
        if (!enabled) return false
        if (FirebaseApp.getApps(context).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setProjectId(BuildConfig.FCM_PROJECT_ID)
                .setApplicationId(BuildConfig.FCM_APP_ID)
                .setApiKey(BuildConfig.FCM_API_KEY)
                .setGcmSenderId(BuildConfig.FCM_SENDER_ID)
                .build()
            runCatching { FirebaseApp.initializeApp(context, options) }.getOrNull() ?: return false
        }
        return true
    }

    private suspend fun token(): String? = suspendCancellableCoroutine { continuation ->
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { continuation.resume(it) }
            .addOnFailureListener { continuation.resume(null) }
    }
}
