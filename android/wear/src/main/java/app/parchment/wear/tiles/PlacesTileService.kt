package app.parchment.wear.tiles

import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material3.buttonGroup
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconButton
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.parchment.lib.time.formatDurationLong
import app.parchment.wear.MainActivity
import app.parchment.wear.R
import app.parchment.wear.container
import app.parchment.wear.lib.i18n.translate
import app.parchment.wear.services.glance.GlanceSurfaces
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future

/** The Places tile (31g): up to four frequents as icon buttons with their times, and Search at the edge. */
class PlacesTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onTileRequest(request: RequestBuilders.TileRequest) = scope.future {
        val t = translate()
        val context = container.store.context.value
        val times = container.glance.data.value.times
        val places = context?.frequents.orEmpty().take(MAX_PLACES)
        val layout = materialScope(this@PlacesTileService, request.deviceConfiguration, defaultColorScheme = parchmentTileScheme) {
            primaryLayout(
                titleSlot = { text(t("watch.store.name").layoutString) },
                mainSlot = {
                    if (places.isEmpty()) {
                        text(t("watch.home.noPlaces").layoutString, maxLines = 3)
                    } else {
                        buttonGroup {
                            places.forEach { place ->
                                buttonGroupItem {
                                    val time = times[place.id]?.let { formatDurationLong(it.seconds, t("directions.duration.hoursLong"), t("directions.duration.minutes")) }
                                    LayoutElementBuilders.Column.Builder()
                                        .setWidth(androidx.wear.protolayout.DimensionBuilders.expand())
                                        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                                        .addContent(
                                            iconButton(
                                                onClick = openApp(this@PlacesTileService, "${MainActivity.OPEN_ROUTE}/${place.id}"),
                                                modifier = LayoutModifier.contentDescription(listOfNotNull(place.name, time).joinToString(", ")),
                                                iconContent = { icon(placeIconId(place.kind)) },
                                            ),
                                        )
                                        .addContent(text((time ?: place.name).layoutString, maxLines = 1))
                                        .build()
                                }
                            }
                        }
                    }
                },
                bottomSlot = {
                    textEdgeButton(onClick = openApp(this@PlacesTileService, MainActivity.OPEN_SEARCH)) { text(t("general.search").layoutString) }
                },
            )
        }
        TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(GlanceSurfaces.FRESHNESS_MS)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
            .build()
    }

    override fun onTileResourcesRequest(request: RequestBuilders.ResourcesRequest) = scope.future {
        ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).apply {
            PLACE_ICONS.forEach { (id, res) -> addIdToImageMapping(id, drawableResource(res)) }
        }.build()
    }

    override fun onTileAddEvent(requestParams: androidx.wear.tiles.EventBuilders.TileAddEvent) = GlanceSurfaces.added(this, "tile-places")
    override fun onTileRemoveEvent(requestParams: androidx.wear.tiles.EventBuilders.TileRemoveEvent) = GlanceSurfaces.removed(this, "tile-places")

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        private const val RESOURCES_VERSION = "1"
        const val MAX_PLACES = 4
        private val PLACE_ICONS = mapOf("home" to R.drawable.ic_home, "work" to R.drawable.ic_work, "school" to R.drawable.ic_school, "place" to R.drawable.ic_place)
        private fun placeIconId(kind: String?) = kind?.takeIf { it in PLACE_ICONS } ?: "place"
        fun placeIcon(kind: String?): Int = PLACE_ICONS.getValue(placeIconId(kind))
    }
}
