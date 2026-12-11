package app.parchment.lib.layers

// The `route` slot of the web's lib/map/style/layer-slots.ts (`aboveTransitBeforeId`, `routeBandLift`): a trip's
// line draws above every transit ribbon, ghosts included, and under the network's station symbols.

/** A style layer as the slot rules see it. */
data class SlotLayer(val id: String, val symbol: Boolean)

/** Where a layer goes: below [id], or on top when it is null. */
data class Before(val id: String?)

private fun SlotLayer.isNetworkLine() = id.startsWith("portolan-") && !symbol

/** Just above the network's last line layer, ignoring [band]; null when no network is drawn, so the slot's own anchor holds. */
fun aboveTransitBefore(layers: List<SlotLayer>, band: Set<String>): Before? {
    val rest = layers.filter { it.id !in band }
    val last = rest.indexOfLast { it.isNetworkLine() }
    if (last < 0) return null
    return Before(rest.getOrNull(last + 1)?.id)
}

/** The [band] layers to move, in draw order, and where, once a ribbon has mounted above them; null when none has. */
fun routeBandLift(layers: List<SlotLayer>, band: Set<String>): Pair<List<String>, Before>? {
    val first = layers.indexOfFirst { it.id in band }
    if (first < 0 || layers.drop(first).none { it.isNetworkLine() }) return null
    val before = aboveTransitBefore(layers, band) ?: return null
    return layers.filter { it.id in band }.map { it.id } to before
}
