package app.parchment.components.map.layers

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

/** The string for a web i18n key that comes from data, named as Android names it (`.` → `_`); the key itself if there's none. */
@SuppressLint("DiscouragedApi", "LocalContextGetResourceValueCall")
@Composable
fun webString(key: String): String {
    val context = LocalContext.current
    val id = context.resources.getIdentifier(key.replace('.', '_'), "string", context.packageName)
    return if (id == 0) key else stringResource(id)
}
