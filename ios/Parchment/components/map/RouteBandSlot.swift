@preconcurrency import MapLibre

/// Each style's `route` slot layers, which Native layers can't mark with metadata, kept above the transit network.
@MainActor
enum RouteBandSlot {
    private static let bands = NSMapTable<MLNStyle, NSMutableSet>.weakToStrongObjects()

    private static func band(_ style: MLNStyle) -> NSMutableSet {
        if let band = bands.object(forKey: style) { return band }
        let band = NSMutableSet()
        bands.setObject(band, forKey: style)
        return band
    }

    private static func ids(_ style: MLNStyle) -> Set<String> {
        let band = band(style)
        for case let id as String in band.allObjects where style.layer(withIdentifier: id) == nil { band.remove(id) }
        return Set(band.compactMap { $0 as? String })
    }

    private static func layers(_ style: MLNStyle) -> [RouteBand.Layer] {
        style.layers.map { RouteBand.Layer(id: $0.identifier, symbol: $0 is MLNSymbolStyleLayer) }
    }

    private static func insert(_ layer: MLNStyleLayer, before: RouteBand.Before, in style: MLNStyle) {
        if let id = before.id, let below = style.layer(withIdentifier: id) { style.insertLayer(layer, below: below) } else { style.addLayer(layer) }
    }

    /// Adds `layer` to the `route` slot: above the transit network when one draws, else wherever `fallback` puts it.
    static func insert(_ layer: MLNStyleLayer, in style: MLNStyle, fallback: () -> Void) {
        let others = ids(style)
        band(style).add(layer.identifier)
        guard let before = RouteBand.aboveTransit(layers(style), band: others) else { return fallback() }
        insert(layer, before: before, in: style)
    }

    /// `routeBandLift`: puts the slot's layers back over ribbons that mounted after them.
    static func lift(in style: MLNStyle) {
        let band = ids(style)
        guard !band.isEmpty, let (ids, before) = RouteBand.lift(layers(style), band: band) else { return }
        for id in ids {
            guard let layer = style.layer(withIdentifier: id) else { continue }
            style.removeLayer(layer)
            insert(layer, before: before, in: style)
        }
    }
}
