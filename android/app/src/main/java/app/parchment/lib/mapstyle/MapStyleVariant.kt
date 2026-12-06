package app.parchment.lib.mapstyle

/** One exported basemap style, named as the export names it: `<style>-<flavor>-<poi>-<roads>`. */
data class MapStyleVariant(
    val mapStyle: String,
    val dark: Boolean,
    val poiStyle: String,
    val hdRoads: Boolean,
) {
    private val flavor get() = if (dark) "dark" else "light"

    val key get() = "$mapStyle-$flavor-$poiStyle-${if (hdRoads) "hd" else "sd"}"

    /** Sprites are shared by every POI style and road setting of a map style and flavor. */
    val spriteKey get() = "$mapStyle-$flavor"
}
