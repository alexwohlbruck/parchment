package app.parchment.stores.guidance

import androidx.datastore.preferences.core.booleanPreferencesKey
import app.parchment.stores.PreferenceStorage

/** What this install remembers of guidance's permission flow, so each one-time step stays one-time. */
class GuidancePermissionStore(storage: PreferenceStorage) {
    private val explainer = storage.persisted(EXPLAINER_SEEN, read = { it == true }, write = { it })
    private val asked = storage.persisted(LOCATION_ASKED, read = { it == true }, write = { it })
    private val notice = storage.persisted(NOTIFICATIONS_NOTICE_SHOWN, read = { it == true }, write = { it })

    var explainerSeen: Boolean
        get() = explainer.value
        set(value) { explainer.value = value }

    var locationAsked: Boolean
        get() = asked.value
        set(value) { asked.value = value }

    var notificationsNoticeShown: Boolean
        get() = notice.value
        set(value) { notice.value = value }

    private companion object {
        val EXPLAINER_SEEN = booleanPreferencesKey("guidance-permission-explainer-seen")
        val LOCATION_ASKED = booleanPreferencesKey("guidance-permission-location-asked")
        val NOTIFICATIONS_NOTICE_SHOWN = booleanPreferencesKey("guidance-permission-notifications-notice")
    }
}
