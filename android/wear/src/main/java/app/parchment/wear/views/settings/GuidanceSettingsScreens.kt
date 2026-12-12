package app.parchment.wear.views.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.wear.R
import app.parchment.wear.components.modeIcon
import app.parchment.wear.components.t
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.stores.guidance.GuidanceSettings

/** *Guide on* (31k): for each mode, whether Start guides on this watch or on the phone when the phone is in reach. */
@Composable
fun GuideOnScreen(values: GuidanceSettings.Values, set: (mode: String, watch: Boolean) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.watch__settings__guideOn__title))
                }
            }
            TravelMode.entries.forEach { mode ->
                item {
                    ListSubHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        Text(t(mode.labelKey))
                    }
                }
                listOf(true to R.string.watch__settings__guideOn__watch, false to R.string.watch__settings__guideOn__phone).forEach { (watch, label) ->
                    item {
                        RadioButton(
                            selected = values.guidesOnWatch(mode.id) == watch,
                            onSelect = { set(mode.id, watch) },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
            }
        }
    }
}

/** *Continue on this watch* (31k): for each mode, whether the watch takes over when the guiding phone is left behind. */
@Composable
fun ContinueOnWatchScreen(values: GuidanceSettings.Values, set: (mode: String, on: Boolean) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.watch__settings__continueOnWatch))
                }
            }
            TravelMode.entries.filter { it != TravelMode.Transit }.forEach { mode ->
                item {
                    SwitchButton(
                        checked = values.continuesOnWatch(mode.id),
                        onCheckedChange = { set(mode.id, it) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(modeIcon(mode), contentDescription = null) },
                        transformation = SurfaceTransformation(spec),
                        label = { Text(t(mode.labelKey)) },
                    )
                }
            }
        }
    }
}
