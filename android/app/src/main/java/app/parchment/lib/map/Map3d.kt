package app.parchment.lib.map

/** The 3D a map draws: terrain, objects, buildings and their shadows. */
data class Map3d(val terrain: Boolean, val objects: Boolean, val buildings: Boolean, val shadows: ShadowMode) {
    val decks get() = decksWanted(terrain, objects)

    companion object {
        val Flat = Map3d(terrain = false, objects = false, buildings = false, shadows = ShadowMode.Off)
    }
}

/** The user's 3D settings, held flat under battery saver without touching them. */
fun map3d(terrain: Boolean, objects: Boolean, buildings: Boolean, shadows: ShadowMode, saving: Boolean) =
    if (saving) Map3d.Flat else Map3d(terrain, objects, buildings, shadows)
