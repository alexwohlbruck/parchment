@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The saved places on the map (`bookmarks-layer.service.ts`): every place switched on as a dot that grows into a
/// marker with its glyph, and while a collection is open, its places as full badges with names
/// (`collection-markers-layer.service.ts`).
@MainActor
final class SavedPlacesLayers {
    static let sourceId = "bookmarks-source-internal"
    static let circlesId = "bookmarks-circles-internal"
    static let iconsId = "bookmarks-icons-internal"
    static let markersSourceId = "collection-markers-source-internal"
    static let markersId = "collection-markers-internal"
    static let labelsId = "collection-labels-internal"

    /// `DOT` in `core-layers.ts`.
    private enum Dot {
        static let zoom = (hidden: 10.0, min: 10.5, collapsed: 13.5, marker: 14.0, full: 15.0)
        static let radius = (min: 1.0, collapsed: 2.5, marker: 6.0, full: plateSize / 2)
    }
    private static let plateSize = 19.0
    private static let glyphRatio = 0.57
    private static let imageSize = 24.0
    private static let halo = (light: "#FFFFFF", dark: "#0D0D0D", width: 1.5, blur: 0.4)

    private weak var style: MLNStyle?
    private var styleJSON: String?
    private var dark = false
    private var places: [SavedPlaces.Place] = []
    private var markers: [Bookmark] = []
    private var glyphs: Set<String> = []
    private var badgeNames: Set<String> = []

    func attach(to style: MLNStyle, styleJSON: String?, dark: Bool) {
        self.style = style
        self.styleJSON = styleJSON
        self.dark = dark
        glyphs = []
        badgeNames = []
        for id in [Self.labelsId, Self.markersId, Self.iconsId, Self.circlesId] {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        }
        drawPlaces()
        drawMarkers()
    }

    func show(places: [SavedPlaces.Place], markers: [Bookmark]) {
        if places != self.places {
            self.places = places
            drawPlaces()
        }
        if markers != self.markers {
            self.markers = markers
            drawMarkers()
        }
    }

    /// The saved place or open-collection marker under a tap, by id.
    func placeId(at point: CGPoint, in mapView: MLNMapView, hitSize: CGFloat) -> String? {
        let ids = [Self.markersId, Self.circlesId].filter { style?.layer(withIdentifier: $0)?.isVisible == true }
        guard !ids.isEmpty else { return nil }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        for id in ids {
            if let hit = mapView.visibleFeatures(in: box, styleLayerIdentifiers: [id]).first?.attribute(forKey: "id") as? String { return hit }
        }
        return nil
    }

    private var contrast: String { dark ? Self.halo.dark : Self.halo.light }

    // MARK: all saved places

    private func drawPlaces() {
        guard let style else { return }
        let features = places.map { place -> MLNPointFeature in
            let feature = MLNPointFeature()
            feature.coordinate = CLLocationCoordinate2D(latitude: place.coordinates.lat, longitude: place.coordinates.lng)
            feature.attributes = [
                "id": place.id, "color": ThemeColor.hex(place.look.color),
                "glyph": glyph(icon: place.look.icon ?? "Bookmark", pack: place.look.iconPack, in: style),
            ]
            return feature
        }
        let source = upsertSource(Self.sourceId, features, in: style)
        if style.layer(withIdentifier: Self.circlesId) == nil { insert(circleLayer(source), into: style) }
        if style.layer(withIdentifier: Self.iconsId) == nil { insert(iconLayer(source), into: style) }
        style.layer(withIdentifier: Self.circlesId)?.isVisible = !places.isEmpty
        style.layer(withIdentifier: Self.iconsId)?.isVisible = !places.isEmpty
    }

    private func circleLayer(_ source: MLNSource) -> MLNCircleStyleLayer {
        let layer = MLNCircleStyleLayer(identifier: Self.circlesId, source: source)
        layer.minimumZoomLevel = Float(Dot.zoom.hidden)
        layer.circleColor = NSExpression(mglJSONObject: ["to-color", ["get", "color"]])
        layer.circleRadius = Self.ramp([(Dot.zoom.min, Dot.radius.min), (Dot.zoom.collapsed, Dot.radius.collapsed),
                                        (Dot.zoom.marker, Dot.radius.marker), (Dot.zoom.full, Dot.radius.full)])
        let opacity = Self.ramp([(Dot.zoom.hidden, 0), (Dot.zoom.min, 1)])
        layer.circleOpacity = opacity
        layer.circleStrokeOpacity = opacity
        layer.circleStrokeWidth = Self.ramp([(Dot.zoom.collapsed, 0.5), (Dot.zoom.full, 1.5)])
        layer.circleStrokeColor = NSExpression(forConstantValue: UIColor(css: CSSColor(contrast)!))
        layer.circlePitchAlignment = NSExpression(forConstantValue: "viewport")
        layer.circleScaleAlignment = NSExpression(forConstantValue: "viewport")
        return layer
    }

    private func iconLayer(_ source: MLNSource) -> MLNSymbolStyleLayer {
        let layer = MLNSymbolStyleLayer(identifier: Self.iconsId, source: source)
        layer.minimumZoomLevel = Float(Dot.zoom.collapsed)
        layer.iconImageName = NSExpression(forKeyPath: "glyph")
        layer.iconScale = Self.ramp([(Dot.zoom.collapsed, Self.glyphSize(radius: Dot.radius.collapsed)),
                                     (Dot.zoom.marker, Self.glyphSize(radius: Dot.radius.marker)),
                                     (Dot.zoom.full, Self.glyphSize(radius: Dot.radius.full))])
        layer.iconOpacity = Self.ramp([(Dot.zoom.collapsed, 0), (Dot.zoom.marker, 1)])
        layer.iconAllowsOverlap = NSExpression(forConstantValue: true)
        layer.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        layer.iconPitchAlignment = NSExpression(forConstantValue: "viewport")
        layer.iconRotationAlignment = NSExpression(forConstantValue: "viewport")
        return layer
    }

    /// `markerGlyphSizeForRadius`: the glyph image's scale for a dot of this radius.
    static func glyphSize(radius: Double) -> Double {
        ((radius * 2 * glyphRatio) / imageSize * 1000).rounded() / 1000
    }

    /// `bm-<pack>-<icon>`: the glyph alone in the contrast colour, 24 points at twice the pixels.
    private func glyph(icon: String, pack: IconPack, in style: MLNStyle) -> String {
        let name = "bm-\(pack.rawValue)-\(icon)"
        guard !glyphs.contains(name) else { return name }
        let image = Self.glyphImage(icon: icon, pack: pack, color: UIColor(css: CSSColor(contrast)!))
        style.setImage(image, forName: name)
        glyphs.insert(name)
        return name
    }

    /// A glyph alone in one colour, 24 points at twice the pixels, as the `bm-` images draw.
    static func glyphImage(icon: String, pack: IconPack, color: UIColor, size side: Double = imageSize) -> UIImage {
        let size = CGSize(width: side, height: side)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in
            switch pack {
            case .lucide:
                let text = LucideIcon.glyph(icon) as NSString
                let font = UIFont(name: LucideIcon.fontName, size: side) ?? .systemFont(ofSize: side)
                let attributes: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color]
                let bounds = text.size(withAttributes: attributes)
                text.draw(at: CGPoint(x: (size.width - bounds.width) / 2, y: (size.height - bounds.height) / 2), withAttributes: attributes)
            case .maki:
                UIImage(named: MakiIcon.assetName(icon))?.withTintColor(color, renderingMode: .alwaysOriginal)
                    .draw(in: CGRect(origin: .zero, size: size))
            }
        }
    }

    // MARK: the open collection

    private func drawMarkers() {
        guard let style else { return }
        let flavor = dark ? "dark" : "light"
        let features = markers.enumerated().compactMap { index, bookmark -> MLNPointFeature? in
            guard let point = bookmark.coordinates else { return nil }
            let look = Frequents.chipMeta(bookmark).look
            let paint = markerPaint(ThemeColor.hex(look.color), flavor: flavor)
            let feature = MLNPointFeature()
            feature.coordinate = CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng)
            var attributes: [String: Any] = [
                "id": bookmark.id, "badge": badge(icon: look.icon ?? "Bookmark", pack: look.iconPack, paint: paint, in: style),
                "ink": paint.ink, "sortKey": index, "drawOrder": markers.count - index,
            ]
            if !bookmark.name.isEmpty { attributes["name"] = bookmark.name }
            feature.attributes = attributes
            return feature
        }
        let source = upsertSource(Self.markersSourceId, features, in: style)
        if style.layer(withIdentifier: Self.labelsId) == nil { insert(labelLayer(source), into: style) }
        if style.layer(withIdentifier: Self.markersId) == nil { insert(markerLayer(source), into: style) }
        style.layer(withIdentifier: Self.labelsId)?.isVisible = !markers.isEmpty
        style.layer(withIdentifier: Self.markersId)?.isVisible = !markers.isEmpty
    }

    private func markerPaint(_ color: String, flavor: String) -> PoiBadgeColors {
        Self.markerPaint(color, dark: dark)
    }

    /// `markerPaint(color, 'disc', isDark)` as badge colours, with the basemap's lift.
    static func markerPaint(_ color: String, dark: Bool) -> PoiBadgeColors {
        let lift = BasemapStyleService.shared.poiBadgeColors()[dark ? "dark" : "light"]?["default"]?.lift ?? "rgba(0,0,0,0.25)"
        let tint = customColorTint(color, variant: .solid, isDark: dark)
        let ink = tint?.foreground ?? (dark ? "#0C0C0C" : "#FFFFFF")
        return PoiBadgeColors(plate: tint?.background ?? color, ink: ink, ring: tint?.ring ?? ink, lift: lift)
    }

    private func badge(icon: String, pack: IconPack, paint: PoiBadgeColors, in style: MLNStyle) -> String {
        let name = "collection-badge|\(pack.rawValue)|\(icon)|\(paint.plate)|\(paint.ink)"
        guard !badgeNames.contains(name) else { return name }
        style.setImage(PoiBadgeRenderer.draw(icon: icon, pack: pack, parts: paint, metrics: BasemapStyleService.shared.poiBadgeMetrics()),
                       forName: name)
        badgeNames.insert(name)
        return name
    }

    private func markerLayer(_ source: MLNSource) -> MLNSymbolStyleLayer {
        let layer = MLNSymbolStyleLayer(identifier: Self.markersId, source: source)
        layer.iconImageName = NSExpression(forKeyPath: "badge")
        layer.iconAllowsOverlap = NSExpression(forConstantValue: true)
        layer.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        layer.symbolSortKey = NSExpression(forKeyPath: "drawOrder")
        return layer
    }

    private func labelLayer(_ source: MLNSource) -> MLNSymbolStyleLayer {
        let layer = SearchResultsLayers.poiLabelLayer(identifier: Self.labelsId, source: source,
                                                      look: BasemapPoiLook.resolve(styleJSON: styleJSON), dark: dark)
        layer.symbolSortKey = NSExpression(forKeyPath: "sortKey")
        return layer
    }

    // MARK: helpers

    private func upsertSource(_ id: String, _ features: [MLNPointFeature], in style: MLNStyle) -> MLNSource {
        let shape = MLNShapeCollectionFeature(shapes: features)
        if let source = style.source(withIdentifier: id) as? MLNShapeSource {
            source.shape = shape
            return source
        }
        let source = MLNShapeSource(identifier: id, shape: shape)
        style.addSource(source)
        return source
    }

    /// Above the basemap's POIs and the search results, below the selected-place pin.
    private func insert(_ layer: MLNStyleLayer, into style: MLNStyle) {
        if let below = style.layer(withIdentifier: SearchResultsLayers.labelsId) ?? style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: below)
        } else {
            style.addLayer(layer)
        }
    }

    private static func ramp(_ stops: [(Double, Double)]) -> NSExpression {
        NSExpression(mglJSONObject: ["interpolate", ["linear"], ["zoom"]] + stops.flatMap { [$0.0, $0.1] })
    }
}
