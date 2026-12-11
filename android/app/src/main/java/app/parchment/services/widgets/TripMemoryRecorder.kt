package app.parchment.services.widgets

import android.content.Context
import app.parchment.lib.widgets.watchedLine
import app.parchment.types.SelectedMode
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Notes each trip guidance starts in the widgets' trip memory: the mode to its destination, as Directions selects it, and the lines it rides. */
object TripMemoryRecorder {
    fun record(context: Context, scope: CoroutineScope, store: WidgetStore, trip: TripOption, segments: List<TimelineSegment>) {
        val end = segments.lastOrNull()?.geometry?.lastOrNull() ?: return
        val mode = if (trip.mode == "cycling") SelectedMode.BIKING else trip.mode
        val lines = segments.mapNotNull(::watchedLine)
        val now = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            store.update { it.copy(tripMemory = it.tripMemory.record(end, mode, lines, now)) }
            WidgetRefreshWorker.refreshNow(context)
        }
    }
}
