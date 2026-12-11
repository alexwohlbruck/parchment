package app.parchment.services.widgets


/** The widgets on the home screen, as the refresh job sees them; the widget components implement it. */
interface WidgetSurfaces {
    suspend fun any(): Boolean

    /** Whether a Nearby departures widget is on the home screen. */
    suspend fun nearby(): Boolean

    /** Whether a Line status widget is on the home screen. */
    suspend fun lineStatus(): Boolean

    /** Whether a Want to go widget is on the home screen. */
    suspend fun wantToGo(): Boolean

    /** Whether a widget showing friends (Friends, Around you) is on the home screen. */
    suspend fun friends(): Boolean

    /** Whether an Around you widget is on the home screen. */
    suspend fun aroundYou(): Boolean

    /** Whether a Your week widget is on the home screen. */
    suspend fun yourWeek(): Boolean

    /** Whether a Leave by widget is on the home screen. */
    suspend fun leaveBy(): Boolean

    suspend fun redraw()
}
