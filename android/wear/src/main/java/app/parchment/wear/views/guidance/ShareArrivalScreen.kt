package app.parchment.wear.views.guidance

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.wear.R
import app.parchment.wear.components.Header

/** A friend Share arrival (31o) can tell. */
data class ArrivalFriend(val handle: String, val name: String)

/** The trip page's Share arrival row: who is hearing about the trip, or the button that picks them. */
data class ArrivalRow(val sharingWith: String?, val queued: Boolean, val canShare: Boolean, val open: () -> Unit)

/** Which friends hear *{name} is on the way, arriving at 9:14*. A lone friend comes chosen. */
@Composable
fun ShareArrivalScreen(friends: List<ArrivalFriend>, share: (List<String>) -> Unit) {
    var chosen by remember(friends) { mutableStateOf(if (friends.size == 1) setOf(friends[0].handle) else emptySet()) }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = {
            EdgeButton(onClick = { share(friends.map { it.handle }.filter(chosen::contains)) }, enabled = chosen.isNotEmpty()) {
                Text(stringResource(R.string.general__share))
            }
        },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(stringResource(R.string.watch__guidance__shareArrival), spec) }
            friends.forEach { friend ->
                item {
                    SwitchButton(
                        checked = friend.handle in chosen,
                        onCheckedChange = { on -> chosen = if (on) chosen + friend.handle else chosen - friend.handle },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(friend.name) },
                    )
                }
            }
        }
    }
}
