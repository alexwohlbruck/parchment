package app.parchment.components.map.streetview

import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import app.parchment.components.ui.HoverTooltip
import app.parchment.components.map.controls.MapControlButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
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
    val label = rememberTranslate()("settings.mapSettings.controls.streetView")
    HoverTooltip(label) {
        MapControlButton(
            onClick = { setCoverage(library, container.layersStore::setGroupVisible, container.layersStore::setLayerVisible, !on) },
            modifier = modifier.semantics { toggleableState = ToggleableState(on) },
            selected = on,
        ) {
            Icon(painterResource(R.drawable.ic_streetview), contentDescription = label)
        }
    }
}
