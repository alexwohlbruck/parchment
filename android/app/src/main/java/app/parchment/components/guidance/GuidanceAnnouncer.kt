package app.parchment.components.guidance

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.components.ui.rememberScreenReaderOn

/**
 * Reads guidance's prompts to a screen reader while the voice is muted, at the moment the voice would have spoken them,
 * through a hidden assertive live region. With the voice on, it says nothing, so no prompt is heard twice.
 */
@Composable
fun GuidanceAnnouncer() {
    if (!rememberScreenReaderOn()) return
    val store = LocalAppContainer.current.guidanceStore
    var prompt by remember { mutableStateOf("") }
    LaunchedEffect(store) { store.silentPrompts.collect { prompt = it } }
    Box(
        Modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Assertive
            contentDescription = prompt
        },
    )
}
