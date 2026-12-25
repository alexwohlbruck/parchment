package app.parchment.components.map.streetview

import app.parchment.components.ui.floatingContainer
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.streetview.ControlVisibility
import app.parchment.lib.streetview.streetViewControlShown

/** The web's mobile breakpoint, below which the control waits for the coverage to be on. */
private const val TABLET_WIDTH_DP = 768

/** `StreetViewControl.vue`: turns the Street imagery coverage on and off, shown as its setting says. */
@Composable
fun StreetViewControl(modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val settings by container.mapStore.settings.collectAsStateWithLifecycle()
    val tablet = LocalConfiguration.current.screenWidthDp >= TABLET_WIDTH_DP
    val on = library.coverageVisible()
    if (!streetViewControlShown(ControlVisibility.from(settings.streetView, tablet), library.hasCoverage(), on)) return
    val scheme = MaterialTheme.colorScheme
    SmallFloatingActionButton(
        onClick = { setCoverage(library, container.layersStore::setGroupVisible, container.layersStore::setLayerVisible, !on) },
        modifier = modifier.semantics { role = Role.Switch; selected = on },
        shape = FloatingActionButtonDefaults.smallShape,
        containerColor = if (on) scheme.secondaryContainer else scheme.floatingContainer,
        contentColor = if (on) scheme.onSecondaryContainer else scheme.onSurface,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp, pressedElevation = 3.dp),
    ) {
        Icon(painterResource(R.drawable.ic_streetview), rememberTranslate()("settings.mapSettings.controls.streetView"))
    }
}
