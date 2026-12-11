package app.parchment.components.widgets

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import app.parchment.services.widgets.WidgetSurfaces

/** The Glance widgets behind [WidgetSurfaces]: which kinds are on the home screen, and how to redraw them. */
class GlanceWidgetSurfaces(private val context: Context) : WidgetSurfaces {
    private val manager get() = GlanceAppWidgetManager(context)

    override suspend fun any() = listOf(LeaveByWidget::class.java, NearbyDeparturesWidget::class.java, LineStatusWidget::class.java, WantToGoWidget::class.java, FriendsWidget::class.java, AroundYouWidget::class.java, YourWeekWidget::class.java)
        .any { manager.getGlanceIds(it).isNotEmpty() }

    override suspend fun nearby() = manager.getGlanceIds(NearbyDeparturesWidget::class.java).isNotEmpty()

    override suspend fun lineStatus() = manager.getGlanceIds(LineStatusWidget::class.java).isNotEmpty()

    override suspend fun wantToGo() = manager.getGlanceIds(WantToGoWidget::class.java).isNotEmpty()

    override suspend fun friends() = manager.getGlanceIds(FriendsWidget::class.java).isNotEmpty()

    override suspend fun aroundYou() = manager.getGlanceIds(AroundYouWidget::class.java).isNotEmpty()

    override suspend fun yourWeek() = manager.getGlanceIds(YourWeekWidget::class.java).isNotEmpty()

    override suspend fun leaveBy() = manager.getGlanceIds(LeaveByWidget::class.java).isNotEmpty()

    override suspend fun redraw() {
        LeaveByWidget().updateAll(context)
        NearbyDeparturesWidget().updateAll(context)
        LineStatusWidget().updateAll(context)
        WantToGoWidget().updateAll(context)
        FriendsWidget().updateAll(context)
        AroundYouWidget().updateAll(context)
        YourWeekWidget().updateAll(context)
    }
}
