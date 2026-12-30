package app.parchment.wear.views.outdoors

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import app.parchment.wear.R
import app.parchment.wear.components.ActionRow
import app.parchment.wear.components.Header

/** The map's options (31n): marking where you stand, and Backtrack. */
@Composable
fun MapOptionsScreen(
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
            if (canMark) item { ActionRow(Icons.Filled.Flag, stringResource(R.string.watch__map__markLocation), null, spec, onClick = mark) }
            item {
                if (recording) ActionRow(Icons.Filled.Stop, stringResource(R.string.watch__backtrack__stop), null, spec, onClick = stop)
                else ActionRow(Icons.Filled.FiberManualRecord, stringResource(R.string.watch__backtrack__start), null, spec, onClick = record)
            }
            if (canRetrace) item { ActionRow(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.watch__backtrack__retrace), null, spec, onClick = retrace) }
        }
    }
}
