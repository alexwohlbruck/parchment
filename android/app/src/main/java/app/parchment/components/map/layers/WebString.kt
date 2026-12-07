package app.parchment.components.map.layers

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.parchment.lib.place.Translate

/** The string for a web i18n key that comes from data, named as Android names it (`.` → `_`); the key itself if there's none. */
@SuppressLint("DiscouragedApi", "LocalContextGetResourceValueCall")
@Composable
fun webString(key: String): String {
    val context = LocalContext.current
    val id = context.resources.getIdentifier(key.replace('.', '_'), "string", context.packageName)
    return if (id == 0) key else stringResource(id)
}

/** [Translate] over the app's copies of the web's strings, which number named placeholders in the English order. */
@Composable
fun rememberTranslate(): Translate {
    val context = LocalContext.current
    return remember(context) { { key, args -> context.webString(key, args) } }
}

/** The string for a web i18n key, or null when the app has none. */
@SuppressLint("DiscouragedApi")
fun Context.webStringOrNull(key: String): String? {
    val id = resources.getIdentifier(key.replace('.', '_'), "string", packageName)
    return if (id == 0) null else getString(id)
}

@SuppressLint("DiscouragedApi")
fun Context.webString(key: String, args: Map<String, String> = emptyMap()): String {
    // Generated-style resources (`.` → `__`) keep the web's `{name}` placeholders, filled here until `t()` lands.
    val raw = resources.getIdentifier(key.replace(".", "__"), "string", packageName)
    if (raw != 0) return args.entries.fold(getString(raw)) { text, (name, value) -> text.replace("{$name}", value) }
    val id = resources.getIdentifier(key.replace('.', '_'), "string", packageName)
    if (id == 0) return key
    val order = PLACEHOLDER_ORDER[key] ?: args.keys.toList()
    return getString(id, *order.map { args[it].orEmpty() }.toTypedArray())
}

/** Strings with more than one placeholder, by their names in order. */
private val PLACEHOLDER_ORDER = mapOf(
    "place.hours.opensDay" to listOf("day", "time"),
    "place.hours.localTimeNotice" to listOf("time", "zone"),
    "place.gallery.viewPhoto" to listOf("n", "total"),
)

/** One of a web string's `singular | plural` forms, chosen as vue-i18n does for [count]. */
fun Translate.plural(key: String, count: Number, args: Map<String, String> = emptyMap()): String {
    val forms = this(key, args).split(" | ")
    return forms[if (count.toDouble() == 1.0 || forms.size == 1) 0 else 1]
}
