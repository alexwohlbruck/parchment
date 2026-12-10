package app.parchment.components.widgets

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.services.widgets.WidgetStore
import app.parchment.services.widgets.WidgetSurfaces

/** The Glance widgets behind [WidgetSurfaces]: which places they show and how to redraw them. */
class GlanceWidgetSurfaces(
    private val context: Context,
    private val store: WidgetStore,
    private val snapshot: () -> PlatformSnapshot,
) : WidgetSurfaces {
    private val manager get() = GlanceAppWidgetManager(context)

    override suspend fun any() = manager.getGlanceIds(DeparturesWidget::class.java).isNotEmpty() || manager.getGlanceIds(TripTimeWidget::class.java).isNotEmpty()

    override suspend fun stops() = shown(DeparturesWidget::class.java) { DeparturesWidget.defaultPlace(it.places) }

    override suspend fun trips() = shown(TripTimeWidget::class.java) { TripTimeWidget.defaultPlace(it.frequents) }

    override suspend fun redraw() {
        DeparturesWidget().updateAll(context)
        TripTimeWidget().updateAll(context)
        DirectionsHomeWidget().updateAll(context)
    }

    private suspend fun shown(widget: Class<out GlanceAppWidget>, default: (PlatformSnapshot) -> SnapshotPlace?): Set<SnapshotPlace> {
        val snapshot = snapshot()
        return manager.getGlanceIds(widget).mapNotNull { id -> snapshot.place(store.placeFor(manager.getAppWidgetId(id))) ?: default(snapshot) }.toSet()
    }
}
