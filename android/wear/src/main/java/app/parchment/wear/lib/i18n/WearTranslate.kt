package app.parchment.wear.lib.i18n

import android.annotation.SuppressLint
import android.content.Context
import app.parchment.lib.i18n.MessageFormat
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.resourceName

/** The web's `t()` over the watch's generated strings, for services, tiles and complications; the key itself when missing. */
@SuppressLint("DiscouragedApi")
fun Context.translate(): Translate {
    val resources = resources
    val lookup = { key: String -> resources.getIdentifier(resourceName(key), "string", packageName).takeIf { it != 0 }?.let(resources::getString) }
    return Translate { key, args, count -> lookup(key)?.let { MessageFormat.format(it, named = args, count = count, resolve = lookup) } ?: key }
}
