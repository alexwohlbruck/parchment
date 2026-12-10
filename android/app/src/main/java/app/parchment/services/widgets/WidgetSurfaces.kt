package app.parchment.services.widgets

import app.parchment.lib.platform.SnapshotPlace

/** The widgets on the home screen, as the refresh job sees them; the widget components implement it. */
interface WidgetSurfaces {
    suspend fun any(): Boolean

    /** The saved places departures widgets show. */
    suspend fun stops(): Set<SnapshotPlace>

    /** The frequents trip time widgets show. */
    suspend fun trips(): Set<SnapshotPlace>

    /** Whether a Leave by widget is on the home screen. */
    suspend fun leaveBy(): Boolean

    suspend fun redraw()
}
