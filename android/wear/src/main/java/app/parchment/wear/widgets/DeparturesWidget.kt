@file:SuppressLint("RestrictedApi")

package app.parchment.wear.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteImage
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.fillMaxWidth
import androidx.compose.remote.creation.compose.modifier.size
import androidx.compose.remote.creation.compose.state.RemoteImageBitmap
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.remote.creation.compose.text.RemoteTextOverflow
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.core.ActiveWearWidgetHandle
import androidx.glance.wear.core.WearWidgetParams
import androidx.wear.compose.remote.material3.RemoteButton
import androidx.wear.compose.remote.material3.RemoteButtonDefaults
import androidx.wear.compose.remote.material3.RemoteMaterialTheme
import androidx.wear.compose.remote.material3.RemoteText
import app.parchment.lib.widgets.NearbyLine
import app.parchment.services.transit.fittedBulletBitmap
import app.parchment.wear.MainActivity
import app.parchment.wear.container
import app.parchment.wear.lib.glance.nearestStation
import app.parchment.wear.lib.glance.nextDeparture
import app.parchment.wear.services.glance.GlanceSurfaces
import app.parchment.wear.tiles.DeparturesTileService
import java.util.Date

/**
 * The Departures tile as a Wear OS 7 widget (31g): the next departure when small, the tile's station and lines when
 * large. Runs show their clock time, which stays right between refreshes; a widget can't count minutes on its own.
 */
class DeparturesWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData {
        val t = context.container.translate
        val now = System.currentTimeMillis()
        val nearby = context.container.glance.data.value.nearby
        val clock = DateFormat.getTimeFormat(context)
        fun row(line: NearbyLine) = DepartureRow(line.headsign, clock.format(Date(line.departuresMs.first())), bullet(context, line))
        val empty = t("platform.widget.nearby.none")
        if (params.isSmall) {
            val next = nextDeparture(nearby, now)?.let { row(it.line) }
            return WearWidgetDocument { NextDepartureRow(next, empty) }
        }
        val station = nearestStation(nearby, now)
        val rows = station?.lines.orEmpty().take(DeparturesTileService.MAX_ROWS).map(::row)
        return WearWidgetDocument { StationDepartures(station?.name ?: t("platform.widget.nearby.title"), rows, empty) }
    }

    override suspend fun onAdded(context: Context, widgetHandle: ActiveWearWidgetHandle) {
        GlanceSurfaces.added(context, SURFACE)
        context.container.glanceRefresh.refresh()
    }

    override suspend fun onRemoved(context: Context, widgetHandle: ActiveWearWidgetHandle) = GlanceSurfaces.removed(context, SURFACE)

    private fun bullet(context: Context, line: NearbyLine): Bitmap {
        val density = context.resources.displayMetrics.density
        return fittedBulletBitmap(
            context, line.bullet.label, line.bullet.color, line.bullet.textColor,
            (DeparturesTileService.BULLET_H * density).toInt(), (DeparturesTileService.BULLET_W * density).toInt(),
        )
    }

    private companion object {
        const val SURFACE = "widget-departures"
    }
}

@AssociateWithGlanceWearWidget(DeparturesWidget::class)
class DeparturesWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = DeparturesWidget()
}

private class DepartureRow(val headsign: String, val time: String, val bullet: Bitmap)

@RemoteComposable
@Composable
private fun Bullet(row: DepartureRow) {
    RemoteImage(
        RemoteImageBitmap(row.bullet.asImageBitmap()),
        contentDescription = null,
        modifier = RemoteModifier.size(DeparturesTileService.BULLET_W.rdp, DeparturesTileService.BULLET_H.rdp),
    )
}

@RemoteComposable
@Composable
private fun NextDepartureRow(row: DepartureRow?, empty: String) {
    RemoteMaterialTheme {
        val modifier = RemoteModifier.fillMaxSize().clickable(openAppAction(MainActivity.OPEN_NEARBY))
        if (row == null) {
            RemoteBox(modifier, contentAlignment = RemoteAlignment.Center) {
                RemoteText(empty.rs, style = RemoteMaterialTheme.typography.bodySmall, maxLines = 2, overflow = RemoteTextOverflow.Ellipsis)
            }
            return@RemoteMaterialTheme
        }
        RemoteRow(modifier, horizontalArrangement = RemoteArrangement.spacedBy(8.rdp), verticalAlignment = RemoteAlignment.CenterVertically) {
            Bullet(row)
            RemoteColumn {
                RemoteText(row.time.rs, style = RemoteMaterialTheme.typography.titleMedium, maxLines = 1)
                RemoteText(row.headsign.rs, style = RemoteMaterialTheme.typography.bodySmall, maxLines = 1, overflow = RemoteTextOverflow.Ellipsis)
            }
        }
    }
}

@RemoteComposable
@Composable
private fun StationDepartures(title: String, rows: List<DepartureRow>, empty: String) {
    RemoteMaterialTheme {
        RemoteColumn(RemoteModifier.fillMaxSize(), verticalArrangement = RemoteArrangement.spacedBy(4.rdp), horizontalAlignment = RemoteAlignment.CenterHorizontally) {
            RemoteText(title.rs, style = RemoteMaterialTheme.typography.titleSmall, maxLines = 1, overflow = RemoteTextOverflow.Ellipsis)
            if (rows.isEmpty()) {
                RemoteText(empty.rs, style = RemoteMaterialTheme.typography.bodySmall, maxLines = 2, overflow = RemoteTextOverflow.Ellipsis)
            }
            rows.forEach { row ->
                RemoteButton(
                    onClick = openAppAction(MainActivity.OPEN_NEARBY),
                    modifier = RemoteModifier.fillMaxWidth(),
                    colors = RemoteButtonDefaults.filledTonalButtonColors(),
                    icon = { Bullet(row) },
                    secondaryLabel = { RemoteText(row.time.rs) },
                    label = { RemoteText(row.headsign.rs, maxLines = 1) },
                )
            }
        }
    }
}
