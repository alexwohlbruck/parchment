package app.parchment.components.place.widgets

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.components.ui.shimmer
import app.parchment.lib.place.SUPPORTED_WIDGETS
import app.parchment.lib.place.descriptorKey
import app.parchment.lib.place.staticWidgetData
import app.parchment.lib.place.widgetQuery
import app.parchment.types.WidgetDataType
import app.parchment.types.WidgetDescriptor
import app.parchment.types.WidgetResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A widget's data: still loading, or loaded. A failed widget has no entry and draws nothing. */
@Immutable
sealed interface WidgetState {
    data object Loading : WidgetState
    data class Loaded(val response: WidgetResponse) : WidgetState
}

/**
 * The web's `useWidgets`: static descriptors decode straight away, async ones fetch in parallel. A new list of
 * [descriptors] (another place) or a change to [complex] cancels the requests in flight and starts over.
 */
@Composable
fun rememberWidgetStates(descriptors: List<WidgetDescriptor>, complex: Boolean): Map<String, WidgetState> {
    val service = LocalAppContainer.current.placeService
    val states by produceState(emptyMap<String, WidgetState>(), descriptors, complex) {
        val supported = descriptors.filter { it.type in SUPPORTED_WIDGETS }
        value = supported.mapNotNull { descriptor ->
            val state = if (descriptor.dataType == WidgetDataType.STATIC) staticWidgetData(descriptor)?.let(WidgetState::Loaded) else WidgetState.Loading
            state?.let { descriptorKey(descriptor) to it }
        }.toMap()
        coroutineScope {
            supported.filter { it.dataType == WidgetDataType.ASYNC }.forEach { descriptor ->
                launch {
                    val key = descriptorKey(descriptor)
                    val loaded = try {
                        WidgetState.Loaded(service.widget(descriptor.type, widgetQuery(descriptor, complex)))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    value = if (loaded != null) value + (key to loaded) else value - key
                }
            }
        }
    }
    return states
}

/** The placeholder an async widget shows while it loads, at its descriptor's estimated height. */
@Composable
fun WidgetSkeleton(descriptor: WidgetDescriptor, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().heightIn(min = descriptor.estimatedHeight.dp).shimmer(RoundedCornerShape(8.dp)))
}
