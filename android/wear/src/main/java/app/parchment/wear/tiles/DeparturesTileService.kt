package app.parchment.wear.tiles

import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.EventBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.parchment.lib.widgets.nearbyAt
import app.parchment.services.transit.fittedBulletBitmap
import app.parchment.wear.MainActivity
import app.parchment.wear.container
import app.parchment.wear.lib.i18n.translate
import app.parchment.wear.services.glance.GlanceSurfaces
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch

/** The Departures tile (31g): the nearest station, its next three lines with bullets and live minutes, and Refresh. */
class DeparturesTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onTileRequest(request: RequestBuilders.TileRequest) = scope.future {
        if (request.currentState.lastClickableId == REFRESH) container.glanceRefresh.refresh()
        val t = translate()
        val now = System.currentTimeMillis()
        val station = container.glance.data.value.nearby?.let { nearbyAt(now, it.stations) }?.firstOrNull()
        val rows = station?.lines.orEmpty().take(MAX_ROWS)
        val layout = materialScope(this@DeparturesTileService, request.deviceConfiguration, defaultColorScheme = parchmentTileScheme) {
            primaryLayout(
                titleSlot = { text((station?.name ?: t("platform.widget.nearby.title")).layoutString, maxLines = 1) },
                mainSlot = {
                    if (rows.isEmpty()) {
                        text(t("platform.widget.nearby.none").layoutString, maxLines = 2)
                    } else {
                        LayoutElementBuilders.Column.Builder().setWidth(expand()).apply {
                            rows.forEachIndexed { i, line ->
                                addContent(
                                    button(
                                        onClick = openApp(this@DeparturesTileService, MainActivity.OPEN_NEARBY, "line-$i"),
                                        width = expand(),
                                        colors = filledTonalButtonColors(),
                                        iconContent = {
                                            LayoutElementBuilders.Image.Builder().setResourceId(bulletId(i)).setWidth(dp(BULLET_W)).setHeight(dp(BULLET_H)).build()
                                        },
                                        labelContent = { text(line.headsign.layoutString, maxLines = 1) },
                                        secondaryLabelContent = { text(minutesUntil(line.departuresMs.first(), now, t("place.transit.min"))) },
                                    ),
                                )
                            }
                        }.build()
                    }
                },
                bottomSlot = { textEdgeButton(onClick = androidx.wear.protolayout.modifiers.clickable(id = REFRESH)) { text(t("platform.widget.refresh").layoutString) } },
            )
        }
        TileBuilders.Tile.Builder()
            .setResourcesVersion(rows.joinToString("|") { "${it.bullet.label}${it.bullet.color}" })
            .setFreshnessIntervalMillis(GlanceSurfaces.FRESHNESS_MS)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
            .build()
    }

    override fun onTileResourcesRequest(request: RequestBuilders.ResourcesRequest) = scope.future {
        val station = container.glance.data.value.nearby?.let { nearbyAt(System.currentTimeMillis(), it.stations) }?.firstOrNull()
        val density = resources.displayMetrics.density
        ResourceBuilders.Resources.Builder().setVersion(request.version).apply {
            station?.lines.orEmpty().take(MAX_ROWS).forEachIndexed { i, line ->
                val bitmap = fittedBulletBitmap(this@DeparturesTileService, line.bullet.label, line.bullet.color, line.bullet.textColor, (BULLET_H * density).toInt(), (BULLET_W * density).toInt())
                addIdToImageMapping(bulletId(i), bitmapResource(bitmap))
            }
        }.build()
    }

    override fun onTileAddEvent(requestParams: EventBuilders.TileAddEvent) {
        GlanceSurfaces.added(this, "tile-departures")
        scope.launch { container.glanceRefresh.refresh() }
    }

    override fun onTileRemoveEvent(requestParams: EventBuilders.TileRemoveEvent) = GlanceSurfaces.removed(this, "tile-departures")

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private companion object {
        const val MAX_ROWS = 2
        const val REFRESH = "refresh"
        const val BULLET_H = 22f
        const val BULLET_W = 40f
        fun bulletId(i: Int) = "bullet-$i"
    }
}
