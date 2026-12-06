package app.parchment.lib.mapstyle

/** The map under the overlays, stored under the web's `basemap` names. */
enum class Basemap(val id: String) {
    Standard("standard"), Hybrid("hybrid"), Satellite("satellite");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: Standard
    }
}

/**
 * One exported basemap style, named as the export names it: `<style>-<flavor>-<poi>-<roads>` for
 * Standard, `<style>-hybrid-<poi>-<roads>` and `<style>-aerial`. Hybrid's labels are always drawn in
 * the dark flavor and Aerial's sky in the light one, whatever the app theme.
 */
data class MapStyleVariant(
    val mapStyle: String,
    val dark: Boolean,
    val poiStyle: String,
    val hdRoads: Boolean,
    val basemap: Basemap = Basemap.Standard,
) {
    /** The flavor the style is drawn in: Hybrid's labels are dark, Aerial's sky light. */
    val flavor
        get() = when (basemap) {
            Basemap.Standard -> if (dark) "dark" else "light"
            Basemap.Hybrid -> "dark"
            Basemap.Satellite -> "light"
        }

    private val looks get() = "$poiStyle-${if (hdRoads) "hd" else "sd"}"

    val key
        get() = when (basemap) {
            Basemap.Standard -> "$mapStyle-$flavor-$looks"
            Basemap.Hybrid -> "$mapStyle-hybrid-$looks"
            Basemap.Satellite -> "$mapStyle-aerial"
        }

    /** Sprites are shared by every POI style and road setting of a map style and flavor. */
    val spriteKey get() = "$mapStyle-$flavor"
}
