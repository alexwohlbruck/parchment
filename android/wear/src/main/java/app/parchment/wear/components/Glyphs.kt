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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.parchment.lib.i18n.MessageFormat
import app.parchment.wear.lib.directions.TravelMode

/** A frequent's Material icon by its kind; a favourite gets the place pin. */
fun placeIcon(kind: String?): ImageVector = when (kind) {
    "home" -> Icons.Filled.Home
    "work" -> Icons.Filled.Work
    "school" -> Icons.Filled.School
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

/** The same, by web key, for keys chosen at runtime (`directions.modes.*`). */
@Composable
fun t(key: String, vararg args: Pair<String, Any?>): String {
    val resources = LocalContext.current.resources
    @Suppress("DiscouragedApi")
    val id = resources.getIdentifier(key.replace(".", "__"), "string", LocalContext.current.packageName)
    return if (id == 0) key else MessageFormat.format(resources.getString(id), named = args.toMap())
}
