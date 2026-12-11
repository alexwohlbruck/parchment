package app.parchment.components.guidance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.guidance.GuidanceSnapshot

/** The guidance a cut-short process left behind, offered until it's taken up, discarded or guidance starts anew. */
@Stable
class GuidanceResumeOfferState(initial: GuidanceSnapshot?) {
    var snapshot by mutableStateOf(initial)

    val shown: Boolean get() = snapshot != null
}

@Composable
fun rememberGuidanceResumeOffer(): GuidanceResumeOfferState {
    val container = LocalAppContainer.current
    val state = remember { GuidanceResumeOfferState(container.resumableGuidance()) }
    val guidance by container.guidanceStore.state.collectAsStateWithLifecycle()
    LaunchedEffect(guidance.isActive) { if (guidance.isActive) state.snapshot = null }
    return state
}

/** After the process was cut short mid-leg: a capsule offering to continue guidance, swiped away to discard. */
@Composable
fun GuidanceResumeOffer(state: GuidanceResumeOfferState, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val starter = rememberGuidanceStarter()

    val dismiss = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismiss.currentValue) {
        if (dismiss.currentValue != SwipeToDismissBoxValue.Settled) {
            container.discardResumableGuidance()
            state.snapshot = null
        }
    }

    AnimatedVisibility(
        visible = state.shown,
        modifier = modifier,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
    ) {
        val offer = state.snapshot ?: return@AnimatedVisibility
        val block = starter.blocked
        SwipeToDismissBox(state = dismiss, backgroundContent = {}) {
            Surface(
                onClick = { if (block != null) starter.openSettings() else starter.start(offer.trip, offer.legIndex, offer.segments) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 6.dp,
            ) {
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (block != null) LucideIcon("MapPinOff", 24.dp)
                    else Icon(painterResource(R.drawable.ic_navigation), contentDescription = null, modifier = Modifier.size(24.dp))
                    Text(
                        when (block) {
                            null -> t("guidance.background.resume", mapOf("place" to (offer.destinationLabel ?: t("guidance.arrival.destination"))))
                            GuidanceBlock.Denied -> t("guidance.background.permission.deniedTitle")
                            GuidanceBlock.Approximate -> t("guidance.background.permission.preciseTitle")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
