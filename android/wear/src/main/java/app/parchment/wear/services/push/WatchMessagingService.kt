package app.parchment.wear.services.push

import app.parchment.wear.container
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.launch

/** FCM on the watch: `sessionRevoked` wipes it at once, even with the app closed, once the server confirms. */
class WatchMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        container.scope.launch { container.registerPush() }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["t"] == SESSION_REVOKED) container.scope.launch { container.auth.wipeIfRevoked() }
    }

    private companion object {
        const val SESSION_REVOKED = "sessionRevoked"
    }
}
