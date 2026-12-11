package app.parchment.lib.i18n

import android.annotation.SuppressLint
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import app.parchment.R

private val invalidNameChars = Regex("[^A-Za-z0-9_]")

/** The generated resource name for a web key, as scripts/export-native-strings.ts writes it. */
fun resourceName(key: String): String = key.replace(".", "__").replace(invalidNameChars, "_")

/** The string's text formatted as the web's `t()`. */
fun Resources.t(@StringRes id: Int, args: Map<String, Any?> = emptyMap(), count: Int? = null): String =
    MessageFormat.format(getString(id), named = args, count = count, resolve = linkResolver(id))

fun Resources.t(@StringRes id: Int, list: List<Any?>, count: Int? = null): String =
    MessageFormat.format(getString(id), list = list, count = count, resolve = linkResolver(id))

@Composable
fun t(@StringRes id: Int, args: Map<String, Any?> = emptyMap(), count: Int? = null): String =
    LocalResources.current.t(id, args, count)

@Composable
fun t(@StringRes id: Int, list: List<Any?>, count: Int? = null): String =
    LocalResources.current.t(id, list, count)

/** The resource for a web key that arrives as data, or null when the web has no such key. */
@SuppressLint("DiscouragedApi")
@StringRes
fun Resources.stringId(key: String): Int? =
    getIdentifier(resourceName(key), "string", getResourcePackageName(R.string.app_name)).takeIf { it != 0 }

/** [t] for a key held as data; the key itself when the web has none. */
fun Resources.t(key: String, args: Map<String, Any?> = emptyMap(), count: Int? = null): String =
    stringId(key)?.let { t(it, args, count) } ?: key

@Composable
fun t(key: String, args: Map<String, Any?> = emptyMap(), count: Int? = null): String =
    LocalResources.current.t(key, args, count)

/** [Translate] over the generated strings, refreshed when the app's language changes. */
@Composable
fun rememberTranslate(): Translate {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    return remember(resources, configuration) { resources.translate() }
}

fun Resources.translate(): Translate = Translate { key, args, count -> t(key, args, count) }

@SuppressLint("DiscouragedApi")
private fun Resources.linkResolver(@StringRes id: Int): (String) -> String? {
    val packageName = getResourcePackageName(id)
    return { key -> getIdentifier(resourceName(key), "string", packageName).takeIf { it != 0 }?.let(::getString) }
}

/** The web locale the app is showing for [locale]: Spanish or else English. */
fun appLocaleTag(locale: java.util.Locale): String = if (locale.language == "es") "es-ES" else "en-US"

/** The app's languages, by their own names. */
val APP_LANGUAGES = listOf("en-US" to "English", "es-ES" to "Español")

/** The per-app language, which the system's own page shows too. The activity takes the change in place. */
@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.TIRAMISU)
fun setAppLanguage(context: android.content.Context, tag: String) {
    context.getSystemService(android.app.LocaleManager::class.java).applicationLocales = android.os.LocaleList.forLanguageTags(tag)
}
