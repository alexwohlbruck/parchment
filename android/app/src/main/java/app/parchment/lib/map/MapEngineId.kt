package app.parchment.lib.map

/** The map engines the apps have, by the web's `MapEngine` ids. The web's others need a browser. */
enum class MapEngineId(val id: String) {
    MapLibre("maplibre"), Ressel("ressel");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: MapLibre
    }
}

/** The engine to run (`resolveMapEngine`): Ressel only where it is [offered] and has not [failed] to start, else MapLibre. */
fun resolveMapEngine(requested: MapEngineId, offered: Boolean, failed: Boolean): MapEngineId =
    if (requested == MapEngineId.Ressel && offered && !failed) MapEngineId.Ressel else MapEngineId.MapLibre
