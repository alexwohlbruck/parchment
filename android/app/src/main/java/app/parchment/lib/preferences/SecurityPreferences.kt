package app.parchment.lib.preferences

import app.parchment.lib.time.isoString
import app.parchment.lib.time.parseIsoMillis
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The account's `app.security`: the key the recovery words were saved for, and when their reminder may next show. */
data class RecoverySecurity(val wordsSavedFor: String? = null, val remindAfter: Long? = null)

/** Null until something is set on this device, so loading never writes over another device's. */
fun RecoverySecurity.toJson(): JsonObject? {
    if (wordsSavedFor == null && remindAfter == null) return null
    return JsonObject(
        listOfNotNull(
            wordsSavedFor?.let { "recoveryWordsSavedFor" to JsonPrimitive(it) },
            remindAfter?.let { "recoveryWordsRemindAfter" to JsonPrimitive(isoString(it)) },
        ).toMap(),
    )
}

/** An account that never saved the section reads as words unsaved and no snooze. */
fun recoverySecurity(remote: JsonElement?): RecoverySecurity {
    val security = remote as? JsonObject
    fun text(key: String) = (security?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
    return RecoverySecurity(text("recoveryWordsSavedFor"), parseIsoMillis(text("recoveryWordsRemindAfter")))
}
