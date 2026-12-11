package app.parchment.lib.map

import app.parchment.types.Coordinates
import java.math.BigDecimal
import kotlin.math.ceil

// The web's lib/map/interaction/external-map-links.ts.

/** A map service by its [brand], a proper noun the web doesn't translate either. */
enum class ExternalMapService(val brand: String) { Osm("OpenStreetMap"), Google("Google Maps"), Apple("Apple Maps"), Yandex("Yandex Maps"), TwoGis("2GIS") }

enum class MapEditor(val brand: String) { Id("OpenStreetMap iD"), Rapid("Rapid"), Josm("JOSM") }

private const val EDITOR_ZOOM = 18

/** The spot in another service's map. Apple opens the Maps app's own link, not the web's embed page. */
fun externalMapUrl(service: ExternalMapService, point: Coordinates, zoom: Double): String {
    val lat = jsNumber(point.lat)
    val lng = jsNumber(point.lng)
    val z = jsNumber(zoom)
    val ceilZoom = ceil(zoom).toInt()
    return when (service) {
        ExternalMapService.Osm -> "https://www.openstreetmap.org/#map=$ceilZoom/$lat/$lng"
        ExternalMapService.Google -> "https://www.google.com/maps/@$lat,$lng,${z}z"
        ExternalMapService.Apple -> "https://maps.apple.com/?ll=$lat,$lng&z=$z"
        ExternalMapService.Yandex -> "https://yandex.com/maps/?ll=$lng%2C$lat&z=$ceilZoom"
        ExternalMapService.TwoGis -> "https://2gis.ae/?m=$lng%2C$lat%2F$z&immersive=on"
    }
}

fun mapEditorUrl(editor: MapEditor, point: Coordinates): String {
    val lat = jsNumber(point.lat)
    val lng = jsNumber(point.lng)
    return when (editor) {
        MapEditor.Id -> "https://www.openstreetmap.org/edit?editor=id#map=$EDITOR_ZOOM/$lat/$lng"
        MapEditor.Rapid -> "https://mapwith.ai/rapid?#map=$EDITOR_ZOOM/$lat/$lng&photo_overlay=mapillary&photo=mapillary/147417114029979"
        MapEditor.Josm -> "http://127.0.0.1:8111/load_and_zoom?left=$lng&right=$lng&top=$lat&bottom=$lat"
    }
}

/** A number as JavaScript prints it in a template string: no exponent, no trailing `.0`. */
fun jsNumber(value: Double): String = BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
