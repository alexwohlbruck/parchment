package app.parchment.lib.i18n

import android.annotation.SuppressLint
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources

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

@SuppressLint("DiscouragedApi")
private fun Resources.linkResolver(@StringRes id: Int): (String) -> String? {
    val packageName = getResourcePackageName(id)
    return { key -> getIdentifier(resourceName(key), "string", packageName).takeIf { it != 0 }?.let(::getString) }
}
