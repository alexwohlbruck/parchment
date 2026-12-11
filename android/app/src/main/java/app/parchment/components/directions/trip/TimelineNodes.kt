package app.parchment.components.directions.trip

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/** A node on the rail guidance can pin the traveller to: a point [At] metres into a segment, a segment's [End], or a ride's [Stop]. */
sealed interface TimelineNode {
    data class At(val segment: Int, val offset: Double) : TimelineNode
    data class End(val segment: Int) : TimelineNode
    /** A ride's stop by its index from the boarding stop. */
    data class Stop(val segment: Int, val index: Int) : TimelineNode
}

/** Where each drawn node's centre sits, in root pixels, while the live timeline shows. */
class TimelineNodes {
    val centers = mutableStateMapOf<TimelineNode, Float>()
}

val LocalTimelineNodes = staticCompositionLocalOf<TimelineNodes?> { null }

/** Reports this view's centre as [nodes] to the live timeline; does nothing on the trip page. */
fun Modifier.timelineNode(vararg nodes: TimelineNode): Modifier = composed {
    val registry = LocalTimelineNodes.current ?: return@composed Modifier
    val keys = nodes.toList()
    DisposableEffect(registry, keys) { onDispose { keys.forEach { registry.centers.remove(it) } } }
    onGloballyPositioned { coordinates ->
        val center = coordinates.positionInRoot().y + coordinates.size.height / 2f
        keys.forEach { if (registry.centers[it] != center) registry.centers[it] = center }
    }
}
