package app.parchment.lib.map

import app.parchment.lib.mapstyle.MapControls

/**
 * Bridges stand on the terrain as decks and tunnels cut into it, so both need the terrain and the 3D objects.
 * Over aerial imagery they would stand on top of the photographed ones, so only the Standard basemap has them.
 */
fun decksWanted(terrain3d: Boolean, objects3d: Boolean, standard: Boolean = true) = terrain3d && objects3d && standard

/** What the engine's decks are set to; the palette is left to the style's metadata. */
data class DeckPlan(val detailSource: String, val deckSourceLayer: String, val drawn: Boolean, val hdRoads: Boolean)

/** What the engine's tunnels are set to; the colours are left to the style's metadata. */
data class TunnelPlan(val tilesUrl: String, val objects: Boolean)

/**
 * The decks for a style whose detail tiles carry [deckPieces], as the web's `applyDecks`; null clears them.
 * A style built before the gate changed is left without decks until its rebuild loads.
 */
fun deckPlan(controls: MapControls, deckPieces: Boolean, terrain3d: Boolean, objects3d: Boolean, hdRoads: Boolean): DeckPlan? {
    val decks = controls.decks ?: return null
    if (!deckPieces || !decksWanted(terrain3d, objects3d)) return null
    return DeckPlan(decks.detailSource, decks.deckSourceLayer, drawn = objects3d, hdRoads = hdRoads)
}

/** The tunnels, on the same gate as the decks; null clears them. */
fun tunnelPlan(controls: MapControls, terrain3d: Boolean, objects3d: Boolean, standard: Boolean = true): TunnelPlan? {
    val tunnels = controls.tunnels ?: return null
    if (!decksWanted(terrain3d, objects3d, standard)) return null
    return TunnelPlan(tunnels.tiles, objects = objects3d)
}
