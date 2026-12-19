package app.parchment.stores.locationhistory

import androidx.datastore.preferences.core.booleanPreferencesKey
import app.parchment.stores.PreferenceStorage

/**
 * Device-wide memory for the shared background location flow: whether Play's disclosure has been shown (once, for
 * both reasons), and which prompts have been answered, which tells a first refusal from never asking.
 */
class BackgroundPermissionStore(storage: PreferenceStorage) {
    private val disclosure = storage.persisted(DISCLOSURE, read = { it == true }, write = { it })
    private val background = storage.persisted(BACKGROUND_ASKED, read = { it == true }, write = { it })
    private val motion = storage.persisted(MOTION_ASKED, read = { it == true }, write = { it })
    private val notifications = storage.persisted(NOTIFICATIONS_ASKED, read = { it == true }, write = { it })

    var disclosureShown: Boolean
        get() = disclosure.value
        set(value) { disclosure.value = value }

    var backgroundAsked: Boolean
        get() = background.value
        set(value) { background.value = value }

    var motionAsked: Boolean
        get() = motion.value
        set(value) { motion.value = value }

    var notificationsAsked: Boolean
        get() = notifications.value
        set(value) { notifications.value = value }

    private companion object {
        val DISCLOSURE = booleanPreferencesKey("background-location-explainer")
        val BACKGROUND_ASKED = booleanPreferencesKey("background-location-asked")
        val MOTION_ASKED = booleanPreferencesKey("activity-recognition-asked")
        val NOTIFICATIONS_ASKED = booleanPreferencesKey("background-notifications-asked")
    }
}
