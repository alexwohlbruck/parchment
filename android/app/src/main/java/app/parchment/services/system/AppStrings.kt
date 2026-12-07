package app.parchment.services.system

import android.annotation.SuppressLint
import android.content.Context
import app.parchment.lib.text.formatMessage

/** A web i18n key's string (`.` → `__` in the resource name, 00b), formatted as vue-i18n would; the key when missing. */
class AppStrings(private val context: Context) {
    @SuppressLint("DiscouragedApi")
    fun t(key: String, args: Map<String, Any?> = emptyMap(), count: Int? = null): String {
        val id = context.resources.getIdentifier(key.replace(".", "__").replace("-", "_"), "string", context.packageName)
        if (id == 0) return key
        return formatMessage(context.getString(id), args, count)
    }
}
