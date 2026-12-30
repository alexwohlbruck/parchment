package app.parchment.wear.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Work
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material.icons.filled.Flag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.parchment.lib.i18n.MessageFormat
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.lib.i18n.translate

/** A frequent's Material icon by its kind; a favourite gets the place pin. */
fun placeIcon(kind: String?): ImageVector = when (kind) {
    "home" -> Icons.Filled.Home
    "work" -> Icons.Filled.Work
    "school" -> Icons.Filled.School
    "flag" -> Icons.Filled.Flag
    else -> Icons.Filled.Place
}

fun modeIcon(mode: TravelMode): ImageVector = when (mode) {
    TravelMode.Walking -> Icons.AutoMirrored.Filled.DirectionsWalk
    TravelMode.Biking -> Icons.AutoMirrored.Filled.DirectionsBike
    TravelMode.Transit -> Icons.Filled.DirectionsTransit
    TravelMode.Driving -> Icons.Filled.DirectionsCar
}

/** A string from the web's i18n JSON with its `{name}` arguments filled in, as the phone's `t()` does. */
@Composable
fun t(@StringRes id: Int, vararg args: Pair<String, Any?>): String = MessageFormat.format(stringResource(id), named = args.toMap())

/** A `one | many` string for [count], which also fills `{count}`. */
@Composable
fun plural(@StringRes id: Int, count: Int): String = MessageFormat.format(stringResource(id), named = mapOf("count" to count), count = count)

/** The same, by web key, for keys chosen at runtime (`directions.modes.*`). */
@Composable
fun t(key: String, vararg args: Pair<String, Any?>): String {
    val context = LocalContext.current
    val translate = remember(context) { context.translate() }
    return translate(key, args.associate { (name, value) -> name to value.toString() })
}
