package app.parchment.wear.services.push

import android.content.Context
import android.os.Build
import android.util.Log
import app.parchment.lib.api.ApiClient
import app.parchment.wear.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The watch as a device only to hold its FCM token (31j), so a revoked session reaches it as a silent push. It never
 * reports a location or becomes primary. Off when the build has no `google-services.json`.
 */
class WatchPushService(private val context: Context, private val api: ApiClient, private val appVersion: String) {
    val enabled get() = BuildConfig.FCM_APP_ID.isNotEmpty()

    /** On sign-in, on launch and on a new token. */
    suspend fun register(server: String, deviceId: String) {
        if (!start()) return
        try {
            val token = FirebaseMessaging.getInstance().token.await()
            val device = buildJsonObject {
                put("deviceId", deviceId)
                put("platform", "wearos")
                put("formFactor", "watch")
                put("appVersion", appVersion)
                put("osVersion", Build.VERSION.RELEASE)
            }
            api.send("POST", "/devices", device.toString(), server = server)
            val push = buildJsonObject {
                put("kind", "fcm")
                put("token", token)
                put("capabilities", buildJsonArray {})
            }
            api.send("PUT", "/devices/current/push-tokens", push.toString(), server = server)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "Push not registered: ${e.message}")
        }
    }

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

    private companion object {
        const val TAG = "WatchPush"
    }
}
