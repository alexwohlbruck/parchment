package app.parchment.services.system

import android.content.Context
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.t

/** The web's `t()` for code without a composition: stores and services. */
class AppStrings(private val context: Context) : Translate {
    override fun translate(key: String, args: Map<String, String>, count: Int?): String = t(key, args, count)

    fun t(key: String, args: Map<String, Any?> = emptyMap(), count: Int? = null): String = context.resources.t(key, args, count)
}
