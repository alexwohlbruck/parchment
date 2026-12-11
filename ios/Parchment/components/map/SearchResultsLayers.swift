@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The search results on the map, as `search-results-layer.service.ts` draws them: each result's POI badge, which
/// never collides or hides, and its name under it in the basemap POIs' lettering, which does.
@MainActor
final class SearchResultsLayers {
    static let sourceId = "search-results-source-internal"
    static let badgesId = "search-results-internal"
    static let labelsId = "search-results-labels-internal"
    /// `POI_LABEL_HALO`, with `POI_PAINT`'s width and blur.
    private static let halo = (light: "#FFFFFF", dark: "#0D0D0D", width: 1.5, blur: 0.4)

    private weak var style: MLNStyle?
    private var look: BasemapPoiLook?
    private var places: [Place] = []
    private var dark = false
    private let badges = PoiBadgeRenderer()

    func attach(to style: MLNStyle, styleJSON: String?, dark: Bool) {
        self.style = style
        self.dark = dark
        look = BasemapPoiLook.resolve(styleJSON: styleJSON)
        badges.reset()
        for id in [Self.labelsId, Self.badgesId] {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        }
        draw()
    }

    func show(_ places: [Place]) {
        guard places != self.places else { return }
        self.places = places
        draw()
    }

    /// The result under a tap, by id.
    func placeId(at point: CGPoint, in mapView: MLNMapView, hitSize: CGFloat) -> String? {
        guard style?.layer(withIdentifier: Self.badgesId) != nil, !places.isEmpty else { return nil }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        let hits = mapView.visibleFeatures(in: box, styleLayerIdentifiers: [Self.badgesId])
        // The nearest badge to the finger, as the topmost of overlapping ones is the best result.
        return hits.min { distance($0, point, mapView) < distance($1, point, mapView) }?.attribute(forKey: "id") as? String
    }

    private func distance(_ feature: MLNFeature, _ point: CGPoint, _ mapView: MLNMapView) -> CGFloat {
        let at = mapView.convert(feature.coordinate, toPointTo: mapView)
        return hypot(at.x - point.x, at.y - point.y)
    }

    private func draw() {
        guard let style else { return }
        let features = features(style)
        let shape = MLNShapeCollectionFeature(shapes: features)
        if let source = style.source(withIdentifier: Self.sourceId) as? MLNShapeSource {
            source.shape = shape
        } else {
            style.addSource(MLNShapeSource(identifier: Self.sourceId, shape: shape))
        }
        guard let source = style.source(withIdentifier: Self.sourceId) else { return }
        if style.layer(withIdentifier: Self.labelsId) == nil { insert(labelLayer(source), into: style) }
        if style.layer(withIdentifier: Self.badgesId) == nil { insert(badgeLayer(source), into: style) }
        style.layer(withIdentifier: Self.labelsId)?.isVisible = !places.isEmpty
        style.layer(withIdentifier: Self.badgesId)?.isVisible = !places.isEmpty
    }

    private func features(_ style: MLNStyle) -> [MLNPointFeature] {
        let flavor = dark ? "dark" : "light"
        return places.enumerated().compactMap { index, place in
            guard let center = place.geometry?.value.center else { return nil }
            let category = SearchResults.category(place)
            let badge = badges.image(icon: SearchResults.iconName(place), pack: SearchResults.iconPack(place),
                                     category: category, flavor: flavor, in: style)
            let feature = MLNPointFeature()
            feature.coordinate = CLLocationCoordinate2D(latitude: center.lat, longitude: center.lng)
            var attributes: [String: Any] = [
                "id": place.id, "badge": badge, "sortKey": index, "drawOrder": places.count - index,
                "ink": ink(category),
            ]
            if let name = place.name?.value, !name.isEmpty, name != place.placeType?.value { attributes["name"] = name }
            feature.attributes = attributes
            return feature
        }
    }

    /// `searchResultLabelPaint`: the solid tint's foreground of the category colour.
    private func ink(_ category: String) -> String {
        let color = CategoryPaletteStore.shared.color(category, dark: dark)
        return customColorTint(color, variant: .solid, isDark: dark)?.foreground ?? color
    }

    private func badgeLayer(_ source: MLNSource) -> MLNSymbolStyleLayer {
        let layer = MLNSymbolStyleLayer(identifier: Self.badgesId, source: source)
        layer.iconImageName = NSExpression(forKeyPath: "badge")
        layer.iconAllowsOverlap = NSExpression(forConstantValue: true)
        layer.iconIgnoresPlacement = NSExpression(forConstantValue: true)
        // The engine draws higher keys last, so the best result sits on top.
        layer.symbolSortKey = NSExpression(forKeyPath: "drawOrder")
        return layer
    }

    private func labelLayer(_ source: MLNSource) -> MLNSymbolStyleLayer {
        let layer = Self.poiLabelLayer(identifier: Self.labelsId, source: source, look: look, dark: dark)
        layer.symbolSortKey = NSExpression(forKeyPath: "sortKey")
        return layer
    }

    /// A name in the feature's `ink` with the POI halo, lettered like the basemap's POI labels (`basemapPoiLook`).
    static func poiLabelLayer(identifier: String, source: MLNSource, look: BasemapPoiLook?, dark: Bool) -> MLNSymbolStyleLayer {
        let layer = MLNSymbolStyleLayer(identifier: identifier, source: source)
        layer.predicate = NSPredicate(format: "name != nil")
        for (key, value) in look?.layout ?? BasemapPoiLook.fallbackLayout {
            apply(key, value, to: layer)
        }
        layer.text = NSExpression(forKeyPath: "name")
        layer.textColor = NSExpression(mglJSONObject: ["to-color", ["get", "ink"]])
        layer.textHaloColor = NSExpression(forConstantValue: UIColor(css: CSSColor(dark ? halo.dark : halo.light)!))
        layer.textHaloWidth = NSExpression(forConstantValue: halo.width)
        layer.textHaloBlur = NSExpression(forConstantValue: halo.blur)
        for (key, value) in look?.paint ?? [:] where key.hasPrefix("text-") {
            apply(key, value, to: layer)
        }
        return layer
    }

    /// Below the selected-place pin, over everything else.
    private func insert(_ layer: MLNStyleLayer, into style: MLNStyle) {
        if let pin = style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) {
            style.insertLayer(layer, below: pin)
        } else {
            style.addLayer(layer)
        }
    }

    /// The style-spec text properties a POI label layer carries, by the engine's names for them.
    private static let textKeys: [String: String] = [
        "text-anchor": "textAnchor", "text-font": "textFontNames", "text-line-height": "textLineHeight",
        "text-max-width": "maximumTextWidth", "text-offset": "textOffset", "text-optional": "textOptional",
        "text-padding": "textPadding", "text-size": "textFontSize", "text-letter-spacing": "textLetterSpacing",
        "text-justify": "textJustification", "text-transform": "textTransform", "text-radial-offset": "textRadialOffset",
        "text-variable-anchor": "textVariableAnchor", "text-halo-blur": "textHaloBlur", "text-halo-color": "textHaloColor",
        "text-halo-width": "textHaloWidth",
    ]

    private static func apply(_ key: String, _ value: JSONValue, to layer: MLNSymbolStyleLayer) {
        guard let engineKey = textKeys[key] else { return }
        layer.setValue(expression(value), forKey: engineKey)
    }

    /// A literal array (a font stack, an offset) would read as an expression whose operator is its first element.
    private static func expression(_ value: JSONValue) -> NSExpression {
        switch value {
        case .string(let text):
            if let color = CSSColor(text) { return NSExpression(forConstantValue: UIColor(css: color)) }
            return NSExpression(forConstantValue: text)
        case .array(let items) where items.allSatisfy({ if case .number = $0 { true } else { false } }):
            let numbers = items.compactMap { if case .number(let n) = $0 { n } else { nil } }
            return numbers.count == 2
                ? NSExpression(forConstantValue: NSValue(cgVector: CGVector(dx: numbers[0], dy: numbers[1])))
                : NSExpression(forConstantValue: numbers)
        case .array(let items) where !items.isEmpty && items.allSatisfy({ if case .string = $0 { true } else { false } })
            && !expressionOperators.contains(items[0].stringValue ?? ""):
            return NSExpression(forConstantValue: items.compactMap(\.stringValue))
        default:
            return NSExpression(mglJSONObject: value.foundationValue)
        }
    }

    private static let expressionOperators: Set = ["literal", "get", "case", "match", "step", "interpolate", "coalesce", "concat", "format"]
}

/// Draws a basemap POI badge for any icon, as `composeBadge` does with the disc plate: the lift, the ring, the plate
/// and the glyph in the ink, in the export's colours and metrics. Each icon, category and flavour is drawn once per style.
@MainActor
final class PoiBadgeRenderer {
    private var added: Set<String> = []
    private var colors: [String: [String: PoiBadgeColors]]?
    private var metrics: PoiBadgeMetrics?

    func reset() {
        added = []
    }

    func image(icon: String, pack: IconPack, category: String, flavor: String, in style: MLNStyle) -> String {
        let name = "search-badge|\(pack == .maki ? "maki" : "lucide")|\(icon)|\(category)|\(flavor)"
        guard !added.contains(name) else { return name }
        let colors = self.colors ?? BasemapStyleService.shared.poiBadgeColors()
        self.colors = colors
        let metrics = self.metrics ?? BasemapStyleService.shared.poiBadgeMetrics()
        self.metrics = metrics
        guard let parts = colors[flavor]?[category] ?? colors[flavor]?["default"] else { return name }
        style.setImage(Self.draw(icon: icon, pack: pack, parts: parts, metrics: metrics), forName: name)
        added.insert(name)
        return name
    }

    static func draw(icon: String, pack: IconPack, parts: PoiBadgeColors, metrics: PoiBadgeMetrics) -> UIImage {
        let plate = metrics.plateSize
        let pad = metrics.ringWidth + metrics.liftBlur * 2 + metrics.liftDrop
        let side = plate + pad * 2
        let center = CGPoint(x: side / 2, y: side / 2)
        func color(_ css: String) -> UIColor { CSSColor(css).map { UIColor(css: $0) } ?? .gray }
        func disc(_ radius: Double) -> CGRect {
            CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)
        }
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: side, height: side))
        return renderer.image { context in
            let cg = context.cgContext
            cg.saveGState()
            cg.setShadow(offset: CGSize(width: 0, height: metrics.liftDrop), blur: metrics.liftBlur * 2, color: color(parts.lift).cgColor)
            color(parts.plate).setFill()
            cg.fillEllipse(in: disc(plate / 2))
            cg.restoreGState()
            color(parts.ring).setFill()
            cg.fillEllipse(in: disc(plate / 2 + metrics.ringWidth))
            color(parts.plate).setFill()
            cg.fillEllipse(in: disc(plate / 2))
            let glyphSize = plate * metrics.glyphRatio
            let glyphRect = disc(glyphSize / 2)
            let ink = color(parts.ink)
            switch pack {
            case .maki:
                UIImage(named: MakiIcon.assetName(icon))?.withTintColor(ink, renderingMode: .alwaysTemplate).draw(in: glyphRect)
            case .lucide:
                let font = UIFont(name: LucideIcon.fontName, size: glyphSize) ?? .systemFont(ofSize: glyphSize)
                let text = NSAttributedString(string: LucideIcon.glyph(icon), attributes: [.font: font, .foregroundColor: ink])
                let size = text.size()
                text.draw(at: CGPoint(x: center.x - size.width / 2, y: center.y - size.height / 2))
            }
        }
    }
}
