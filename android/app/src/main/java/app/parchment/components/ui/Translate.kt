package app.parchment.components.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.parchment.services.system.AppStrings

@Composable
fun rememberStrings(): AppStrings {
    val context = LocalContext.current
    return remember(context) { AppStrings(context) }
}

/** `t(key, args, count)` from 00b, for web keys with arguments or a count. */
@Composable
fun t(key: String, args: Map<String, Any?> = emptyMap(), count: Int? = null): String = rememberStrings().t(key, args, count)
