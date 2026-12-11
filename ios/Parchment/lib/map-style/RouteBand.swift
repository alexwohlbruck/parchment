/// The `route` slot of the web's `lib/map/style/layer-slots.ts` (`aboveTransitBeforeId`, `routeBandLift`): a trip's
/// line draws above every transit ribbon, ghosts included, and under the network's station symbols.
nonisolated enum RouteBand {
    struct Layer: Equatable, Sendable {
        var id: String
        var symbol: Bool
    }

    /// Where a layer goes: below `id`, or on top when it's nil.
    struct Before: Equatable, Sendable {
        var id: String?
    }

    private static func isNetworkLine(_ layer: Layer) -> Bool { layer.id.hasPrefix("portolan-") && !layer.symbol }

    /// Just above the network's last line layer, ignoring `band`; nil when no network draws, so the slot anchor holds.
    static func aboveTransit(_ layers: [Layer], band: Set<String>) -> Before? {
        let rest = layers.filter { !band.contains($0.id) }
        guard let last = rest.lastIndex(where: isNetworkLine) else { return nil }
        return Before(id: last + 1 < rest.count ? rest[last + 1].id : nil)
    }

    /// The `band` layers to move, in draw order, and where, once a ribbon has mounted above them; nil when none has.
    static func lift(_ layers: [Layer], band: Set<String>) -> (ids: [String], before: Before)? {
        guard let first = layers.firstIndex(where: { band.contains($0.id) }),
              layers[first...].contains(where: isNetworkLine),
              let before = aboveTransit(layers, band: band) else { return nil }
        return (layers.filter { band.contains($0.id) }.map(\.id), before)
    }
}
