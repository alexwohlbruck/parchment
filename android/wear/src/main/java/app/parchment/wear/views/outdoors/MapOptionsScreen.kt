package app.parchment.wear.views.outdoors

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.lib.outdoors.WatchMapStyle
import app.parchment.wear.R
import app.parchment.wear.components.ActionRow
import app.parchment.wear.components.Header

/** The map's options (31n): Standard or Outdoors, marking where you stand, and Backtrack. */
@Composable
fun MapOptionsScreen(
    style: WatchMapStyle,
    choose: (WatchMapStyle) -> Unit,
    canMark: Boolean,
    mark: () -> Unit,
    recording: Boolean,
    record: () -> Unit,
    stop: () -> Unit,
    canRetrace: Boolean,
    retrace: () -> Unit,
) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(stringResource(R.string.watch__map__options), spec) }
            listOf(WatchMapStyle.standard to R.string.watch__map__style__standard, WatchMapStyle.outdoors to R.string.watch__map__style__outdoors).forEach { (option, label) ->
                item {
                    RadioButton(
                        selected = style == option,
                        onSelect = { choose(option) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(stringResource(label)) },
                    )
                }
            }
            if (canMark) item { ActionRow(Icons.Filled.Flag, stringResource(R.string.watch__map__markLocation), null, spec, onClick = mark) }
            item {
                if (recording) ActionRow(Icons.Filled.Stop, stringResource(R.string.watch__backtrack__stop), null, spec, onClick = stop)
                else ActionRow(Icons.Filled.FiberManualRecord, stringResource(R.string.watch__backtrack__start), null, spec, onClick = record)
            }
            if (canRetrace) item { ActionRow(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.watch__backtrack__retrace), null, spec, onClick = retrace) }
        }
    }
}
