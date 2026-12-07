@preconcurrency import MapLibre
import UIKit

/// The last places viewed as faint markers (`recent-places-layer.service.ts`): a badge in the category's colour and
/// the title, fading in from zoom 12, under the saved places and search results.
@MainActor
final class RecentPlacesLayers {
    static let sourceId = "recent-places-source-internal"
    static let layerId = "recent-places-internal"
    private static let minZoom = 12.0

    private weak var style: MLNStyle?
    private var styleJSON: String?
    private var dark = false
    private var entries: [RecentPlaceEntry] = []
    private var badges: Set<String> = []

    func attach(to style: MLNStyle, styleJSON: String?, dark: Bool) {
        self.style = style
        self.styleJSON = styleJSON
        self.dark = dark
        badges = []
        if let layer = style.layer(withIdentifier: Self.layerId) { style.removeLayer(layer) }
        draw()
    }

    func show(_ entries: [RecentPlaceEntry]) {
        guard entries != self.entries else { return }
        self.entries = entries
        draw()
    }

    func placeId(at point: CGPoint, in mapView: MLNMapView, hitSize: CGFloat) -> String? {
        guard style?.layer(withIdentifier: Self.layerId)?.isVisible == true else { return nil }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        return mapView.visibleFeatures(in: box, styleLayerIdentifiers: [Self.layerId]).first?.attribute(forKey: "id") as? String
    }

    private func draw() {
        guard let style else { return }
        let features = entries.enumerated().compactMap { index, entry -> MLNPointFeature? in
            guard let point = entry.coordinates else { return nil }
            let paint = SavedPlacesLayers.markerPaint(CategoryPaletteStore.shared.color(entry.category ?? "default", dark: dark), dark: dark)
            let icon = RecentEntries.icon(entry)
            let feature = MLNPointFeature()
            feature.coordinate = CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng)
            feature.attributes = ["id": entry.id, "name": entry.title, "badge": badge(icon.name, icon.pack, paint, in: style),
                                  "ink": paint.ink, "sortKey": index]
            return feature
        }
        let shape = MLNShapeCollectionFeature(shapes: features)
        let source: MLNSource
        if let existing = style.source(withIdentifier: Self.sourceId) as? MLNShapeSource {
            existing.shape = shape
            source = existing
        } else {
            source = MLNShapeSource(identifier: Self.sourceId, shape: shape)
            style.addSource(source)
        }
        if style.layer(withIdentifier: Self.layerId) == nil { insert(layer(source), into: style) }
        style.layer(withIdentifier: Self.layerId)?.isVisible = !entries.isEmpty
    }

    private func layer(_ source: MLNSource) -> MLNSymbolStyleLayer {
        let layer = SearchResultsLayers.poiLabelLayer(identifier: Self.layerId, source: source,
                                                      look: BasemapPoiLook.resolve(styleJSON: styleJSON), dark: dark)
        layer.predicate = nil
        layer.minimumZoomLevel = Float(Self.minZoom)
        layer.iconImageName = NSExpression(forKeyPath: "badge")
        layer.textOptional = NSExpression(forConstantValue: true)
        layer.symbolSortKey = NSExpression(forKeyPath: "sortKey")
        let fade = NSExpression(mglJSONObject: ["interpolate", ["linear"], ["zoom"], Self.minZoom, 0, Self.minZoom + 1, 1])
        layer.iconOpacity = fade
        layer.textOpacity = fade
        return layer
    }

    private func badge(_ icon: String, _ pack: IconPack, _ paint: PoiBadgeColors, in style: MLNStyle) -> String {
        let name = "recent-badge|\(pack.rawValue)|\(icon)|\(paint.plate)|\(paint.ink)"
        guard !badges.contains(name) else { return name }
        style.setImage(PoiBadgeRenderer.draw(icon: icon, pack: pack, parts: paint, metrics: BasemapStyleService.shared.poiBadgeMetrics()),
                       forName: name)
        badges.insert(name)
        return name
    }

    /// In the POI slot: below the saved places, the search results and the pin.
    private func insert(_ layer: MLNStyleLayer, into style: MLNStyle) {
        let above = [SavedPlacesLayers.circlesId, SearchResultsLayers.labelsId, SelectedPlaceLayers.pinLayerId]
        if let below = above.lazy.compactMap({ style.layer(withIdentifier: $0) }).first {
            style.insertLayer(layer, below: below)
        } else {
            style.addLayer(layer)
        }
    }
}
