@file:SuppressLint("RestrictedApi")

package app.parchment.wear.widgets

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.remote.creation.compose.capture.vectorResource
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.capture.RemoteImageVector
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.fillMaxWidth
import androidx.compose.remote.creation.compose.modifier.size
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rf
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.runtime.Composable
import androidx.compose.remote.creation.compose.text.RemoteTextOverflow
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.core.ActiveWearWidgetHandle
import androidx.glance.wear.core.WearWidgetParams
import androidx.wear.compose.remote.material3.RemoteButtonGroup
import androidx.wear.compose.remote.material3.RemoteIcon
import androidx.wear.compose.remote.material3.RemoteIconButton
import androidx.wear.compose.remote.material3.RemoteMaterialTheme
import androidx.wear.compose.remote.material3.RemoteText
import app.parchment.lib.time.formatDurationLong
import app.parchment.wear.MainActivity
import app.parchment.wear.container
import app.parchment.wear.lib.glance.homeOf
import app.parchment.wear.services.glance.GlanceSurfaces
import app.parchment.wear.tiles.PlacesTileService

/** The Places tile as a Wear OS 7 widget (31g): the time Home when small, the tile's four places when large. */
class PlacesWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData {
        val t = context.container.translate
        val places = context.container.store.context.value?.frequents.orEmpty()
        val times = context.container.glance.data.value.times
        fun time(id: String) = times[id]?.let { formatDurationLong(it.seconds, t("directions.duration.hoursLong"), t("directions.duration.minutes")) }
        val empty = t("watch.home.noPlaces")
        if (params.isSmall) {
            val home = homeOf(places)
            val slot = home?.let { PlaceSlot("${MainActivity.OPEN_ROUTE}/${it.id}", PlacesTileService.placeIcon(it.kind), it.name, time(it.id)) }
            return WearWidgetDocument { HomeTime(slot, empty) }
        }
        val slots = places.take(PlacesTileService.MAX_PLACES).map { PlaceSlot("${MainActivity.OPEN_ROUTE}/${it.id}", PlacesTileService.placeIcon(it.kind), it.name, time(it.id)) }
        return WearWidgetDocument { PlaceGrid(slots, empty) }
    }

    override suspend fun onAdded(context: Context, widgetHandle: ActiveWearWidgetHandle) = GlanceSurfaces.added(context, SURFACE)
    override suspend fun onRemoved(context: Context, widgetHandle: ActiveWearWidgetHandle) = GlanceSurfaces.removed(context, SURFACE)

    private companion object {
        const val SURFACE = "widget-places"
    }
}

@AssociateWithGlanceWearWidget(PlacesWidget::class)
class PlacesWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = PlacesWidget()
}

private data class PlaceSlot(val open: String, val icon: Int, val name: String, val time: String?)

@RemoteComposable
@Composable
private fun HomeTime(slot: PlaceSlot?, empty: String) {
    RemoteMaterialTheme {
        if (slot == null) {
            RemoteBox(RemoteModifier.fillMaxSize().clickable(openAppAction(MainActivity.OPEN_SEARCH)), contentAlignment = RemoteAlignment.Center) {
                RemoteText(empty.rs, style = RemoteMaterialTheme.typography.bodySmall, maxLines = 2, overflow = RemoteTextOverflow.Ellipsis)
            }
            return@RemoteMaterialTheme
        }
        RemoteRow(
            RemoteModifier.fillMaxSize().clickable(openAppAction(slot.open)),
            horizontalArrangement = RemoteArrangement.spacedBy(8.rdp),
            verticalAlignment = RemoteAlignment.CenterVertically,
        ) {
            RemoteIcon(RemoteImageVector.vectorResource(slot.icon), contentDescription = null, modifier = RemoteModifier.size(24.rdp))
            RemoteColumn {
                RemoteText((slot.time ?: slot.name).rs, style = RemoteMaterialTheme.typography.titleMedium, maxLines = 1, overflow = RemoteTextOverflow.Ellipsis)
                if (slot.time != null) RemoteText(slot.name.rs, style = RemoteMaterialTheme.typography.bodySmall, maxLines = 1, overflow = RemoteTextOverflow.Ellipsis)
            }
        }
    }
}

@RemoteComposable
@Composable
private fun PlaceGrid(slots: List<PlaceSlot>, empty: String) {
    RemoteMaterialTheme {
        if (slots.isEmpty()) {
            RemoteBox(RemoteModifier.fillMaxSize().clickable(openAppAction(MainActivity.OPEN_SEARCH)), contentAlignment = RemoteAlignment.Center) {
                RemoteText(empty.rs, style = RemoteMaterialTheme.typography.bodySmall, maxLines = 3, overflow = RemoteTextOverflow.Ellipsis)
            }
            return@RemoteMaterialTheme
        }
        RemoteColumn(RemoteModifier.fillMaxSize(), verticalArrangement = RemoteArrangement.SpaceEvenly) {
            slots.chunked(2).forEach { row ->
                RemoteButtonGroup(RemoteModifier.fillMaxWidth()) {
                    row.forEach { slot ->
                        RemoteColumn(RemoteModifier.weight(1f.rf), horizontalAlignment = RemoteAlignment.CenterHorizontally) {
                            RemoteIconButton(onClick = openAppAction(slot.open)) {
                                RemoteIcon(RemoteImageVector.vectorResource(slot.icon), contentDescription = listOfNotNull(slot.name, slot.time).joinToString(", ").rs)
                            }
                            RemoteText((slot.time ?: slot.name).rs, style = RemoteMaterialTheme.typography.labelSmall, maxLines = 1, overflow = RemoteTextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
