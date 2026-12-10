@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// Canvases on the map (`useCanvasRendering`): the switched-on ones under the `map` key and the editor's working
/// copy under `canvas-editor`, as runtime style JSON above the basemap and below the app's own markers. Each render
/// reconciles against what is mounted: new data goes into the live source, and only changed layers are replaced.
@MainActor
final class CanvasMapLayers: CanvasMap {
    private weak var mapView: MLNMapView?
    private weak var style: MLNStyle?
    private var dark = false
    private var mountedLayers: [String: String] = [:]
    private var mountedOrder: [String] = []
    private var mountedVisible: [String: Bool] = [:]
    private var mountedSources: [String: [String: JSONValue]] = [:]
    private var images = Set<CanvasRenderPlan.Image>()
    private var editorLayerIds: [String] = []
    private var publicLayerIds: [String] = []
    private var tracking = false

    /// The app's own overlays canvases sit under, so those stay on top and tappable.
    private static let overlayIds: Set<String> = [
        SavedPlacesLayers.circlesId, SavedPlacesLayers.iconsId, SavedPlacesLayers.markersId, SavedPlacesLayers.labelsId,
        RecentPlacesLayers.layerId, SearchResultsLayers.badgesId, SearchResultsLayers.labelsId, TripLayers.stopsLayerId,
        SelectedPlaceLayers.pinLayerId,
    ]

    func attach(to mapView: MLNMapView) {
        self.mapView = mapView
        CanvasMapStore.shared.map = self
    }

    /// A new style has none of the canvas layers; draw everything again.
    func attach(to style: MLNStyle, dark: Bool) {
        self.style = style
        self.dark = dark
        mountedLayers = [:]
        mountedOrder = []
        mountedVisible = [:]
        mountedSources = [:]
        images = []
        render()
    }

    // MARK: Rendering

    private func render() {
        guard style != nil else { return }
        let plan = withObservationTracking {
            self.plan()
        } onChange: { [weak self] in
            Task { @MainActor in self?.render() }
        }
        apply(plan)
    }

    private func plan() -> CanvasRenderPlan.Plan {
        let store = CanvasMapStore.shared
        let context = Self.context(dark: dark)
        var plan = CanvasRenderPlan.plan(store.mainCanvases(), key: "map", context: context)
        let editor = store.editor.map { CanvasRenderPlan.plan([$0], key: "canvas-editor", context: context) } ?? CanvasRenderPlan.Plan()
        editorLayerIds = editor.layers.map(\.id)
        plan.append(editor)
        let shared = store.publicCanvas.map { CanvasRenderPlan.plan([$0], key: "public-canvas", context: context) } ?? CanvasRenderPlan.Plan()
        publicLayerIds = shared.layers.map(\.id)
        plan.append(shared)
        return plan
    }

    static func context(dark: Bool) -> CanvasRenderPlan.Context {
        let collections = CollectionsStore.shared, bookmarks = BookmarksStore.shared, points = PrivatePointsStore.shared
        let routes = RoutesStore.shared, layers = LayersStore.shared
        return CanvasRenderPlan.Context(
            dark: dark,
            color: { ThemeColor.hex($0) },
            collectionPlaces: { layer in
                guard let id = layer.collectionId else { return [] }
                var byId = collections.byId
                if var collection = byId[id] {
                    if let icon = layer.icon { collection.row["icon"] = .string(icon) }
                    if let color = layer.iconColor { collection.row["iconColor"] = .string(color) }
                    byId[id] = collection
                }
                return SavedPlaces.places(bookmarks: bookmarks.bookmarks, points: points.points,
                                          visibility: SavedPlaces.Visibility(enabled: true, collectionIds: [id]), collections: byId)
            },
            routeGeometry: { id in routes.route(id).flatMap(RouteEnvelope.body)?.geometry },
            people: { FriendLocationsStore.shared.people() },
            libraryConfiguration: { id in
                guard let layer = layers.library.layers.first(where: { $0.id == id }), !OverlayLayers.nonOverlayTypes.contains(layer.type) else { return nil }
                return layer.configuration?.objectValue
            })
    }

    private func apply(_ plan: CanvasRenderPlan.Plan) {
        guard let style else { return }
        register(plan.images, in: style)

        var nextSources: [String: [String: JSONValue]] = [:]
        for (id, spec) in plan.sources { nextSources[id] = spec }
        var rebuilding = Set<String>()
        var updating: [String: JSONValue] = [:]
        for (id, spec) in nextSources {
            guard let previous = mountedSources[id] else { rebuilding.insert(id); continue }
            if Self.shape(previous) == Self.shape(spec) {
                if previous["data"] != spec["data"] { updating[id] = spec["data"] }
            } else {
                rebuilding.insert(id)
            }
        }
        let nextLayers = Dictionary(plan.layers.map { ($0.id, JSONText.string(.object($0.configuration))) }, uniquingKeysWith: { first, _ in first })
        func onRebuilt(_ id: String) -> Bool {
            guard let source = mountedSourceOf[id] else { return false }
            return rebuilding.contains(source)
        }
        for id in mountedOrder where nextLayers[id] == nil || onRebuilt(id) {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
            mountedLayers[id] = nil
        }
        mountedOrder = mountedOrder.filter { mountedLayers[$0] != nil }
        for id in mountedSources.keys where nextSources[id] == nil || rebuilding.contains(id) {
            if let source = style.source(withIdentifier: id) { style.removeSource(source) }
        }
        for (id, spec) in plan.sources where rebuilding.contains(id) {
            do { try style.addSource(identifier: id, json: JSONText.string(.object(spec))) } catch { assertionFailure("canvas source \(id): \(error)") }
        }
        for (id, data) in updating { setData(data, on: id, in: style) }

        var held = 0
        var from = plan.layers.count
        for (index, layer) in plan.layers.enumerated() {
            if mountedLayers[layer.id] == nextLayers[layer.id], held < mountedOrder.count, mountedOrder[held] == layer.id {
                held += 1
                continue
            }
            from = index
            break
        }
        let anchor = anchorId(in: style)
        for (index, layer) in plan.layers.enumerated() {
            if index < from {
                if mountedVisible[layer.id] != layer.visible { style.layer(withIdentifier: layer.id)?.isVisible = layer.visible }
                continue
            }
            if let existing = style.layer(withIdentifier: layer.id) { style.removeLayer(existing) }
            do {
                let added = try style.addLayer(json: JSONText.string(.object(Self.overBuildings(Self.withFont(layer.configuration), id: layer.id))), below: anchor)
                added.isVisible = layer.visible
            } catch {
                assertionFailure("canvas layer \(layer.id): \(error)")
            }
        }
        mountedLayers = nextLayers
        mountedOrder = plan.layers.map(\.id)
        mountedVisible = Dictionary(plan.layers.map { ($0.id, $0.visible) }, uniquingKeysWith: { first, _ in first })
        mountedSources = nextSources
        mountedSourceOf = Dictionary(plan.layers.compactMap { layer in layer.configuration["source"]?.stringValue.map { (layer.id, $0) } },
                                     uniquingKeysWith: { first, _ in first })
    }

    private var mountedSourceOf: [String: String] = [:]

    /// Text needs a font the bundled glyphs carry; the engine's default isn't one.
    private static func withFont(_ configuration: [String: JSONValue]) -> [String: JSONValue] {
        guard var layout = configuration["layout"]?.objectValue, layout["text-field"] != nil, layout["text-font"] == nil else { return configuration }
        layout["text-font"] = ["Geist Medium"]
        var configuration = configuration
        configuration["layout"] = .object(layout)
        return configuration
    }

    /// A mark's stroke drawn above the 3D buildings, as the map tools' lines are; its features carry `groundProfile`.
    private static func overBuildings(_ configuration: [String: JSONValue], id: String) -> [String: JSONValue] {
        guard configuration["type"]?.stringValue == "line", id.contains("-annotations:") else { return configuration }
        var configuration = configuration
        var layout = configuration["layout"]?.objectValue ?? [:]
        var paint = configuration["paint"]?.objectValue ?? [:]
        layout["line-elevation-profile"] = ["coalesce", ["get", "groundProfile"], ""]
        paint["line-depth-occlusion-factor"] = 0
        configuration["layout"] = .object(layout)
        configuration["paint"] = .object(paint)
        return configuration
    }

    private static func shape(_ spec: [String: JSONValue]) -> [String: JSONValue] {
        var shape = spec
        shape["data"] = nil
        return shape
    }

    private func setData(_ data: JSONValue?, on id: String, in style: MLNStyle) {
        guard let source = style.source(withIdentifier: id) as? MLNShapeSource else { return }
        if let url = data?.stringValue {
            source.url = URL(string: url)
        } else if let data, let shape = try? MLNShape(data: Data(JSONText.string(data).utf8), encoding: String.Encoding.utf8.rawValue) {
            source.shape = shape
        }
    }

    /// The lowest of the app's overlays present, or nil for the top of the style.
    private func anchorId(in style: MLNStyle) -> String? {
        style.layers.first { Self.overlayIds.contains($0.identifier) }?.identifier
    }

    // MARK: Images

    private func register(_ needed: Set<CanvasRenderPlan.Image>, in style: MLNStyle) {
        for image in needed.subtracting(images) {
            switch image {
            case .glyph(let icon, let pack):
                let color = UIColor(css: CSSColor(SavedPlaceDots.contrast(dark))!)
                style.setImage(SavedPlacesLayers.glyphImage(icon: icon, pack: IconPack(rawValue: pack) ?? .lucide, color: color), forName: "bm-\(pack)-\(icon)")
            case .marker(let shape, let icon, let color):
                let name = "canvas-marker|\(shape)|\(icon)|\(color)|\(dark ? "dark" : "light")"
                style.setImage(Self.marker(shape: shape, icon: icon, color: color, dark: dark), forName: name)
            case .plate(let plate):
                style.setImage(Self.plate(plate), forName: plate.imageId)
            }
        }
        images.formUnion(needed)
    }

    /// A square plate or a bare glyph on a halo, 24 points, sized by the layer to the pin's radius.
    private static func marker(shape: String, icon: String, color: String, dark: Bool) -> UIImage {
        let paint = SavedPlacesLayers.markerPaint(color, dark: dark)
        let side = 24.0, plate = AnnotationStyle.markerPlateSize
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2
        return UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: format).image { context in
            let contrast = UIColor(css: CSSColor(SavedPlaceDots.contrast(dark))!)
            let glyphSide = plate * 0.57
            let glyphRect = CGRect(x: (side - glyphSide) / 2, y: (side - glyphSide) / 2, width: glyphSide, height: glyphSide)
            if shape == "square" {
                let rect = CGRect(x: (side - plate) / 2, y: (side - plate) / 2, width: plate, height: plate)
                let path = UIBezierPath(roundedRect: rect, cornerRadius: plate * 0.28)
                UIColor(css: CSSColor(paint.plate) ?? CSSColor("#888888")!).setFill()
                path.fill()
                contrast.setStroke()
                path.lineWidth = 1.5
                path.stroke()
                SavedPlacesLayers.glyphImage(icon: icon, pack: .lucide, color: UIColor(css: CSSColor(paint.ink) ?? CSSColor("#FFFFFF")!), size: glyphSide)
                    .draw(in: glyphRect)
            } else {
                let tint = UIColor(css: CSSColor(color) ?? CSSColor("#888888")!)
                let halo = SavedPlacesLayers.glyphImage(icon: icon, pack: .lucide, color: contrast, size: plate * 0.8)
                let haloRect = CGRect(x: (side - plate * 0.8) / 2, y: (side - plate * 0.8) / 2, width: plate * 0.8, height: plate * 0.8)
                for angle in stride(from: 0.0, to: 2 * .pi, by: .pi / 4) {
                    halo.draw(in: haloRect.offsetBy(dx: cos(angle) * 1.2, dy: sin(angle) * 1.2))
                }
                SavedPlacesLayers.glyphImage(icon: icon, pack: .lucide, color: tint, size: plate * 0.8).draw(in: haloRect)
            }
            _ = context
        }
    }

    /// `text-plates.ts`: a 24-point rounded plate that stretches between its corners to fit the text.
    private static func plate(_ plate: AnnotationText.Plate) -> UIImage {
        let side = 24.0, radius = 6.0
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2
        let image = UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: format).image { _ in
            let path = UIBezierPath(roundedRect: CGRect(x: 1, y: 1, width: side - 2, height: side - 2), cornerRadius: radius)
            UIColor(css: CSSColor(plate.fill) ?? CSSColor("#ffffff")!).setFill()
            path.fill()
            if let border = plate.border, let css = CSSColor(border) {
                UIColor(css: css).withAlphaComponent(0.45).setStroke()
                path.lineWidth = 1
                path.stroke()
            }
        }
        let edge = radius + 1
        return image.resizableImage(withCapInsets: UIEdgeInsets(top: edge, left: edge, bottom: edge, right: edge), resizingMode: .stretch)
    }

    // MARK: CanvasMap

    func fly(to camera: CanvasCamera) {
        guard let mapView else { return }
        let target = MLNMapCamera(lookingAtCenter: CLLocationCoordinate2D(latitude: camera.center.lat, longitude: camera.center.lng),
                                  altitude: mapView.camera.altitude, pitch: camera.pitch ?? 0, heading: camera.bearing ?? 0)
        mapView.setCamera(target, withDuration: 0.9, animationTimingFunction: CAMediaTimingFunction(name: .easeInEaseOut))
        mapView.setZoomLevel(camera.zoom, animated: true)
    }

    func fit(_ bounds: [Double]) {
        guard let mapView, bounds.count == 4 else { return }
        if bounds[0] == bounds[2], bounds[1] == bounds[3] {
            mapView.setCenter(CLLocationCoordinate2D(latitude: bounds[1], longitude: bounds[0]), zoomLevel: max(15, mapView.zoomLevel), animated: true)
            return
        }
        let box = MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: bounds[1], longitude: bounds[0]),
                                      ne: CLLocationCoordinate2D(latitude: bounds[3], longitude: bounds[2]))
        let camera = mapView.cameraThatFitsCoordinateBounds(box, edgePadding: UIEdgeInsets(top: 80, left: 60, bottom: 80, right: 60))
        mapView.setCamera(camera, withDuration: 0.9, animationTimingFunction: CAMediaTimingFunction(name: .easeInEaseOut))
    }

    var camera: CanvasCamera? {
        guard let mapView else { return nil }
        let center = mapView.centerCoordinate
        func round(_ value: Double, _ places: Double) -> Double { (value * pow(10, places)).rounded() / pow(10, places) }
        let bearing = round(mapView.direction, 1), pitch = round(Double(mapView.camera.pitch), 1)
        return CanvasCamera(center: Coordinates(lat: round(center.latitude, 6), lng: round(center.longitude, 6)), zoom: round(mapView.zoomLevel, 2),
                            bearing: bearing == 0 ? nil : bearing, pitch: pitch == 0 ? nil : pitch)
    }

    func screenPoint(_ coordinates: Coordinates) -> CGPoint? {
        mapView?.convert(CLLocationCoordinate2D(latitude: coordinates.lat, longitude: coordinates.lng), toPointTo: mapView)
    }

    // MARK: Taps

    /// The topmost of the editor's marks within a square of `hitSize` around the point.
    func mark(at point: CGPoint, hitSize: CGFloat) -> String? {
        guard let mapView, let editor = CanvasMapStore.shared.editor else { return nil }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        let markLayers = Set(editorLayerIds.filter { $0.contains("-annotations:") && style?.layer(withIdentifier: $0)?.isVisible == true })
        guard !markLayers.isEmpty else { return nil }
        let marks = Set(editor.body.annotations.map(\.id))
        return mapView.visibleFeatures(in: box, styleLayerIdentifiers: markLayers).lazy
            .compactMap { $0.attribute(forKey: "id") as? String }.first(where: marks.contains)
    }

    /// A tap on a public canvas's mark or inspectable feature; anything else is left to the map, so POIs still open.
    func publicTap(at point: CGPoint, hitSize: CGFloat) -> Bool {
        let store = CanvasMapStore.shared
        guard let onTap = store.onPublicTap, let mapView, let canvas = store.publicCanvas else { return false }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        let shown = publicLayerIds.filter { style?.layer(withIdentifier: $0)?.isVisible == true }
        let markLayers = Set(shown.filter { $0.contains("-annotations:") })
        let marks = Set(canvas.body.annotations.map(\.id))
        if !markLayers.isEmpty, let mark = mapView.visibleFeatures(in: box, styleLayerIdentifiers: markLayers).lazy
            .compactMap({ $0.attribute(forKey: "id") as? String }).first(where: marks.contains) {
            onTap(.mark(mark))
            return true
        }
        let coordinate = mapView.convert(point, toCoordinateFrom: mapView)
        let prefix = CanvasRenderPlan.scopedId("public-canvas", canvas.id, "")
        for id in shown.reversed() where !markLayers.contains(id) {
            guard let layer = CanvasInspection.owner(of: id, prefix: prefix, layers: canvas.body.layers), let kind = layer.kind,
                  CanvasInspection.inspectable.contains(kind),
                  let feature = mapView.visibleFeatures(in: box, styleLayerIdentifiers: [id]).first else { continue }
            onTap(.feature(properties: CanvasInspection.json(feature.attributes), at: Coordinates(lat: coordinate.latitude, lng: coordinate.longitude),
                           layerKind: kind))
            return true
        }
        return false
    }

    /// While the editor is open every tap is the canvas's: the topmost mark, else an inspectable feature, else nothing.
    func tap(at point: CGPoint, hitSize: CGFloat) -> Bool {
        guard let onTap = CanvasMapStore.shared.onTap, let mapView, let editor = CanvasMapStore.shared.editor else { return false }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        let coordinate = mapView.convert(point, toCoordinateFrom: mapView)
        let shown = editorLayerIds.filter { style?.layer(withIdentifier: $0)?.isVisible == true }
        let markLayers = Set(shown.filter { $0.contains("-annotations:") })
        if let mark = mark(at: point, hitSize: hitSize) {
            onTap(.mark(mark))
            return true
        }
        let prefix = CanvasRenderPlan.scopedId("canvas-editor", editor.id, "")
        for id in shown.reversed() where !markLayers.contains(id) {
            guard let layer = CanvasInspection.owner(of: id, prefix: prefix, layers: editor.body.layers), let kind = layer.kind,
                  CanvasInspection.inspectable.contains(kind),
                  let feature = mapView.visibleFeatures(in: box, styleLayerIdentifiers: [id]).first else { continue }
            onTap(.feature(properties: CanvasInspection.json(feature.attributes), at: Coordinates(lat: coordinate.latitude, lng: coordinate.longitude),
                           layerKind: kind))
            return true
        }
        onTap(.nothing)
        return true
    }
}
