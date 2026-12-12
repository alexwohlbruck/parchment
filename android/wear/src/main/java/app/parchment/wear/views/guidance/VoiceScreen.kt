package app.parchment.wear.views.guidance

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.lib.watch.VoiceMode
import app.parchment.wear.R

@StringRes
fun voiceLabel(voice: VoiceMode): Int = when (voice) {
    VoiceMode.all -> R.string.watch__guidance__voice__all
    VoiceMode.taps -> R.string.watch__guidance__voice__taps
    VoiceMode.off -> R.string.watch__guidance__voice__off
}

fun voiceIcon(voice: VoiceMode): ImageVector = when (voice) {
    VoiceMode.all -> Icons.AutoMirrored.Filled.VolumeUp
    VoiceMode.taps -> Icons.Filled.Vibration
    VoiceMode.off -> Icons.AutoMirrored.Filled.VolumeOff
}

/** The trip's sound (31k): voice and taps, taps only, or silent; the choice is kept for the next trip. */
@Composable
fun VoiceScreen(selected: VoiceMode, select: (VoiceMode) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.guidance__sound__title))
                }
            }
            VoiceMode.entries.forEach { voice ->
                item {
                    RadioButton(
                        selected = voice == selected,
                        onSelect = { select(voice) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(voiceIcon(voice), contentDescription = null) },
                        transformation = SurfaceTransformation(spec),
                        label = { Text(stringResource(voiceLabel(voice))) },
                    )
                }
            }
        }
    }
}
