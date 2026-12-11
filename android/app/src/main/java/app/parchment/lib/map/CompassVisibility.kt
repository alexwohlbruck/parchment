package app.parchment.lib.map

/** When the map's compass shows: the web's `controlSettings.compass`. */
enum class CompassVisibility(val id: String) {
    Always("always"), WhileRotating("while-rotating"), Never("never");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: WhileRotating
    }
}
