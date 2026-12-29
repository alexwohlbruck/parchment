import ParchmentKit
import Ressel
import UIKit

/// The app's own places on Ressel, with the badges, glyphs and pin MapLibre's layers draw.
final class ResselMarkers {
    typealias Layer = ResselDrawing.Layer

    /// The layers a kind of place takes: its badges and, where they give way on their own, its names.
    enum Name {
        static let results = "results", resultNames = "results-names", saved = "saved", savedGlyphs = "saved-glyphs"
        static let markers = "markers", markerNames = "markers-names", recents = "recents", stops = "stops"
        static let context = "context", selected = "selected"
    }

    private struct Mark {
        var id: String
        var name: String?
        var point: Coordinates
        var picture: String
        var ink = ""
    }

    private struct Shown: Equatable {
        var results: [Place]
        var saved: [SavedPlaces.Place]
        var markers: [Bookmark]
        var recents: [RecentPlaceEntry]
        var stops: [TripStopMarker]
        var context: Coordinates?
        var variant: StyleVariant
    }

    private var shown: Shown?
    private var layers: [String: Layer] = [:]
    private var pictures: [String: UIImage] = [:]
    private var given: Set<String> = []

    /// Hands the map the pictures it has not got, which its layers name.
    func givePictures(to map: ResselMap) {
        for (name, picture) in pictures where given.insert(name).inserted {
            guard let pixels = Pixels(picture) else { continue }
            map.putPicture(name: name, width: Int64(pixels.width), height: Int64(pixels.height), ratio: Double(picture.scale),
                           rgba: pixels.rgba, tinted: false)
        }
    }

    func layers(for canvas: MapCanvas) -> [String: Layer] {
        let now = Shown(results: canvas.searchResults, saved: canvas.savedPlaces, markers: canvas.collectionMarkers,
                        recents: canvas.recentPlaces, stops: canvas.tripStops, context: canvas.contextPin?.point, variant: canvas.basemap.variant)
        guard now != shown else { return layers }
        shown = now
        let dark = now.variant.flavor == .dark
        layers = [:]
        drawRecents(now.recents, dark: dark)
        drawSaved(now.saved, dark: dark)
        draw(now.markers.compactMap { mark($0, dark: dark) }, Name.markers, names: Name.markerNames, order: 14, dark: dark)
        draw(now.results.compactMap { mark($0, dark: dark) }, Name.results, names: Name.resultNames, order: 16, dark: dark)
        drawStops(now.stops, dark: dark)
        layers[Name.context] = now.context.flatMap { pin(at: $0, variant: now.variant, order: 19) }
        return layers
    }

    /// The spot under the open place's pin. Unlike a picture it stays in sight behind a building.
    static func spot(at point: Coordinates, color: String) -> Layer {
        Layer(look: ResselDrawing.json(["slot": "label", "order": 17, "key": "id", "circles": [
            "radius": 4.5, "color": color, "edge": "#ffffff", "edgeWidth": 1.5, "glow": 1,
        ] as [String: Any]]), things: ResselDrawing.json([
            ["type": "Feature", "geometry": ["type": "Point", "coordinates": [point.lng, point.lat]], "properties": ["id": "spot"]] as [String: Any],
        ]))
    }

    /// The open place's teardrop.
    func pin(at point: Coordinates, variant: StyleVariant, order: Int = 20) -> Layer? {
        let name = "\(SelectedPlaceLayers.pinImage)|\(variant.spriteKey)"
        if pictures[name] == nil {
            guard let image = BasemapStyleService.shared.spriteImage(SelectedPlaceLayers.pinImage, variant: variant) else { return nil }
            // The map puts the middle of a picture on the place, so the tip has to be there.
            let size = CGSize(width: image.size.width, height: SelectedPlaceLayers.pinTip * 2)
            pictures[name] = Self.renderer(size).image { _ in image.draw(at: .zero) }
        }
        return Layer(look: look(order, points: ["icon": ["literal", name], "whenCrowded": "show"]),
                     things: things([Mark(id: "pin", point: point, picture: name)]))
    }

    // MARK: Kinds

    private func mark(_ place: Place, dark: Bool) -> Mark? {
        guard let center = place.geometry?.value.center else { return nil }
        let category = SearchResults.category(place)
        let flavor = dark ? "dark" : "light"
        let colors = BasemapStyleService.shared.poiBadgeColors()[flavor]
        guard let parts = colors?[category] ?? colors?["default"] else { return nil }
        let color = CategoryPaletteStore.shared.color(category, dark: dark)
        let name = place.name?.value
        return Mark(id: place.id, name: name == place.placeType?.value ? nil : name, point: center,
                    picture: badge(SearchResults.iconName(place), SearchResults.iconPack(place), parts),
                    ink: customColorTint(color, variant: .solid, isDark: dark)?.foreground ?? color)
    }

    private func mark(_ bookmark: Bookmark, dark: Bool) -> Mark? {
        guard let point = bookmark.coordinates else { return nil }
        let look = Frequents.chipMeta(bookmark).look
        let paint = SavedPlacesLayers.markerPaint(ThemeColor.hex(look.color), dark: dark)
        return Mark(id: bookmark.id, name: bookmark.name, point: point, picture: badge(look.icon ?? "Bookmark", look.iconPack, paint), ink: paint.ink)
    }

    /// Badges that always show, over names that give way.
    private func draw(_ marks: [Mark], _ badges: String, names: String, order: Int, dark: Bool) {
        guard !marks.isEmpty else { return }
        let things = things(marks)
        layers[names] = Layer(look: look(order, points: ["label": ["get", "name"], "color": ["get", "ink"], "rank": ["get", "rank"], "whenCrowded": "hide"],
                                         text: text(dark: dark, gap: 13)), things: things)
        layers[badges] = Layer(look: look(order + 1, points: ["icon": ["get", "picture"], "rank": ["get", "rank"], "whenCrowded": "show"]), things: things)
    }

    private func drawRecents(_ entries: [RecentPlaceEntry], dark: Bool) {
        let marks = entries.compactMap { entry -> Mark? in
            guard let point = entry.coordinates else { return nil }
            let paint = SavedPlacesLayers.markerPaint(CategoryPaletteStore.shared.color(entry.category ?? "default", dark: dark), dark: dark)
            let icon = RecentEntries.icon(entry)
            return Mark(id: entry.id, name: entry.title, point: point, picture: badge(icon.name, icon.pack, paint), ink: paint.ink)
        }
        guard !marks.isEmpty else { return }
        layers[Name.recents] = Layer(look: look(10, from: 12, points: [
            "icon": ["get", "picture"], "label": ["get", "name"], "color": ["get", "ink"], "rank": ["get", "rank"], "whenCrowded": "hide",
            "opacity": Self.ramp([(12, 0), (13, 1)]),
        ], text: text(dark: dark)), things: things(marks))
    }

    /// Dots that grow into markers with their glyph.
    func savedLayers(_ places: [SavedPlaces.Place], dark: Bool) -> [String: Layer] {
        layers = [:]
        drawSaved(places, dark: dark)
        return layers
    }

    private func drawSaved(_ places: [SavedPlaces.Place], dark: Bool) {
        typealias Dot = SavedPlacesLayers.Dot
        guard !places.isEmpty else { return }
        let contrast = dark ? "#0D0D0D" : "#FFFFFF"
        let things = things(places.map { place in
            Mark(id: place.id, point: place.coordinates,
                 picture: glyph(place.look.icon ?? "Bookmark", place.look.iconPack, contrast), ink: ThemeColor.hex(place.look.color))
        })
        let opacity = Self.ramp([(Dot.zoom.hidden, 0), (Dot.zoom.min, 1)])
        layers[Name.saved] = Layer(look: ResselDrawing.json(["slot": "label", "order": 12, "key": "id", "zooms": [Dot.zoom.hidden, 24], "circles": [
            "color": ["get", "ink"], "opacity": opacity, "edge": contrast, "edgeOpacity": opacity, "glow": 1,
            "edgeWidth": Self.ramp([(Dot.zoom.collapsed, 0.5), (Dot.zoom.full, 1.5)]),
            "radius": Self.ramp([(Dot.zoom.min, Dot.radius.min), (Dot.zoom.collapsed, Dot.radius.collapsed),
                                 (Dot.zoom.marker, Dot.radius.marker), (Dot.zoom.full, Dot.radius.full)]),
        ] as [String: Any]]), things: things)
        layers[Name.savedGlyphs] = Layer(look: look(13, from: Dot.zoom.collapsed, points: [
            "icon": ["get", "picture"], "whenCrowded": "show", "opacity": Self.ramp([(Dot.zoom.collapsed, 0), (Dot.zoom.marker, 1)]),
            "size": Self.ramp([(Dot.zoom.collapsed, SavedPlacesLayers.glyphSize(radius: Dot.radius.collapsed)),
                               (Dot.zoom.marker, SavedPlacesLayers.glyphSize(radius: Dot.radius.marker)),
                               (Dot.zoom.full, SavedPlacesLayers.glyphSize(radius: Dot.radius.full))]),
        ]), things: things)
    }

    private func drawStops(_ stops: [TripStopMarker], dark: Bool) {
        guard !stops.isEmpty else { return }
        let marks = stops.map { stop in
            Mark(id: "\(stop.index)", name: stop.name, point: stop.point, picture: stop.icon.map { icon in
                badge(icon.name, icon.pack, SavedPlacesLayers.markerPaint(CategoryPaletteStore.shared.color(stop.category, dark: dark), dark: dark))
            } ?? picture("trip-stop|ring|\(dark)") { TripLayers.ring(dark: dark) }, ink: dark ? "#FFFFFF" : "#1A1A1A")
        }
        layers[Name.stops] = Layer(look: look(18, points: [
            "icon": ["get", "picture"], "label": ["get", "name"], "color": ["get", "ink"], "whenCrowded": "show",
        ], text: text(dark: dark, maxWidth: 8)), things: things(marks))
    }

    // MARK: Words

    private func look(_ order: Int, from zoom: Double? = nil, points: [String: Any], text: [String: Any]? = nil) -> String {
        var look: [String: Any] = ["slot": "label", "order": order, "key": "id", "points": points]
        look["zooms"] = zoom.map { [$0, 24] }
        look["text"] = text
        return ResselDrawing.json(look)
    }

    /// The lettering of the basemap's own places. The gap counts from the icon's edge, without an icon from the place.
    private func text(dark: Bool, maxWidth: Double = 7, gap: Double = 3) -> [String: Any] {
        ["size": 13, "color": ["get", "ink"], "halo": dark ? "#0D0D0D" : "#FFFFFF", "haloWidth": 1.5, "maxWidth": maxWidth, "lineHeight": 1.05,
         "side": "below", "gap": gap]
    }

    private func things(_ marks: [Mark]) -> String {
        ResselDrawing.json(marks.enumerated().map { rank, mark in
            ["type": "Feature", "geometry": ["type": "Point", "coordinates": [mark.point.lng, mark.point.lat]],
             "properties": ["id": mark.id, "name": mark.name ?? "", "picture": mark.picture, "ink": mark.ink, "rank": rank]] as [String: Any]
        })
    }

    private static func ramp(_ stops: [(Double, Double)]) -> [Any] {
        ["interpolate", ["linear"], ["zoom"]] + stops.flatMap { [$0.0, $0.1] }
    }

    // MARK: Pictures

    private func badge(_ icon: String, _ pack: IconPack, _ parts: PoiBadgeColors) -> String {
        picture("badge|\(pack.rawValue)|\(icon)|\(parts.plate)|\(parts.ink)|\(parts.ring)") {
            PoiBadgeRenderer.draw(icon: icon, pack: pack, parts: parts, metrics: BasemapStyleService.shared.poiBadgeMetrics())
        }
    }

    private func glyph(_ icon: String, _ pack: IconPack, _ color: String) -> String {
        picture("glyph|\(pack.rawValue)|\(icon)|\(color)") {
            SavedPlacesLayers.glyphImage(icon: icon, pack: pack, color: CSSColor(color).map { UIColor(css: $0) } ?? .white)
        }
    }

    private func picture(_ name: String, draw: () -> UIImage) -> String {
        if pictures[name] == nil { pictures[name] = draw() }
        return name
    }

    private static func renderer(_ size: CGSize) -> UIGraphicsImageRenderer { UIGraphicsImageRenderer(size: size) }

    /// Four bytes a pixel, colours multiplied by their opacity.
    struct Pixels {
        var width: Int
        var height: Int
        var rgba: Data

        init?(_ image: UIImage) {
            guard let picture = image.cgImage else { return nil }
            width = picture.width
            height = picture.height
            var bytes = Data(count: width * height * 4)
            let drawn = bytes.withUnsafeMutableBytes { [width, height] buffer in
                guard let context = CGContext(data: buffer.baseAddress, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                                              space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
                else { return false }
                context.draw(picture, in: CGRect(x: 0, y: 0, width: width, height: height))
                return true
            }
            guard drawn else { return nil }
            rgba = bytes
        }
    }
}
