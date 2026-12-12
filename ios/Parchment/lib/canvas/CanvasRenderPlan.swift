import Foundation
import ParchmentKit

/// The style JSON a canvas draws as (`useCanvasRendering`'s planning, `render/*`): sources and layers per stack item,
/// bottom first, plus the images they name. Pure, so the renderer only reconciles.
nonisolated enum CanvasRenderPlan {
    struct Layer: Equatable {
        var id: String
        var configuration: [String: JSONValue]
        var visible: Bool
    }

    /// An image a layer names, registered on the style before the layer goes in.
    enum Image: Hashable {
        case glyph(icon: String, pack: String)
        case marker(shape: String, icon: String, color: String)
        case plate(AnnotationText.Plate)
    }

    struct Plan: Equatable {
        var sources: [(id: String, spec: [String: JSONValue])] = []
        var layers: [Layer] = []
        var images: Set<Image> = []

        static func == (a: Plan, b: Plan) -> Bool {
            a.layers == b.layers && a.images == b.images && a.sources.map(\.id) == b.sources.map(\.id)
                && zip(a.sources, b.sources).allSatisfy { $0.spec == $1.spec }
        }

        mutating func append(_ other: Plan) {
            sources += other.sources
            layers += other.layers
            images.formUnion(other.images)
        }
    }

    /// What the plan reads outside the body: the theme, a collection's places, a route's line, a borrowed layer.
    struct Context {
        var dark: Bool
        /// A palette name or CSS colour as a literal (`themeColorToHex`).
        var color: (String) -> String = { $0 }
        var collectionPlaces: (CanvasLayer) -> [SavedPlaces.Place] = { _ in [] }
        var routeGeometry: (String) -> [[Double]]? = { _ in nil }
        /// Friends' decrypted positions, for People layers.
        var people: () -> [CanvasPerson] = { [] }
        var libraryConfiguration: (String) -> [String: JSONValue]? = { _ in nil }
    }

    struct Canvas {
        var id: String
        var body: CanvasBody
        var selectedAnnotationId: String?
        var suppressedAnnotationId: String?
    }

    static func scopedId(_ key: String, _ canvasId: String, _ itemId: String, _ suffix: String = "") -> String {
        "canvas-\(key)-\(canvasId)-\(itemId)\(suffix)"
    }

    /// Every canvas in turn, runs of consecutive marks gathered into one source each.
    static func plan(_ canvases: [Canvas], key: String, context: Context) -> Plan {
        var plan = Plan()
        for canvas in canvases {
            var run: [(annotation: CanvasAnnotation, visible: Bool)] = []
            func flush() {
                guard let first = run.first else { return }
                let scope = "annotations:\(first.annotation.id)"
                let marks = run.filter { $0.visible && $0.annotation.id != canvas.suppressedAnnotationId }.map(\.annotation)
                plan.append(runPlan(marks, key: key, canvasId: canvas.id, scope: scope, selected: canvas.selectedAnnotationId, dark: context.dark,
                                     color: context.color))
                run = []
            }
            for (item, visible) in CanvasStack.drawOrder(CanvasStack.entries(canvas.body)) {
                switch item {
                case .annotation(let annotation):
                    run.append((annotation, visible))
                case .layer(let layer):
                    flush()
                    plan.append(layerPlan(layer, visible: visible, key: key, canvasId: canvas.id, context: context))
                }
            }
            flush()
        }
        return plan
    }

    // MARK: Layers

    static func layerPlan(_ layer: CanvasLayer, visible: Bool, key: String, canvasId: String, context: Context) -> Plan {
        let layerId = scopedId(key, canvasId, layer.id)
        let sourceId = scopedId(key, canvasId, layer.id, "-source")
        func make(_ suffix: String, _ configuration: [String: JSONValue]) -> Layer {
            let id = scopedId(key, canvasId, layer.id, suffix)
            var configuration = configuration
            configuration["id"] = .string(id)
            return Layer(id: id, configuration: configuration, visible: visible)
        }
        switch layer.kind {
        case .style, .library:
            let configuration = layer.kind == .style ? layer.configuration : layer.layerId.flatMap(context.libraryConfiguration)
            guard var configuration else { return Plan() }
            configuration["id"] = .string(layerId)
            if var source = configuration["source"]?.objectValue {
                source["id"] = nil
                configuration["source"] = .string(sourceId)
                return Plan(sources: [(sourceId, source)], layers: [Layer(id: layerId, configuration: configuration, visible: visible)])
            }
            return Plan(layers: [Layer(id: layerId, configuration: configuration, visible: visible)])
        case .data:
            var source: [String: JSONValue] = ["type": "geojson", "data": layer.url.map(JSONValue.string) ?? layer.data ?? emptyCollection]
            source.merge(DataPresets.source(render: layer.render, style: layer.style)) { _, new in new }
            let layers = DataPresets.layers(render: layer.render, sourceId: sourceId, style: layer.style, color: context.color).map { make($0.suffix, $0.configuration) }
            return Plan(sources: [(sourceId, source)], layers: layers)
        case .route:
            guard let routeId = layer.routeId, let geometry = context.routeGeometry(routeId), !geometry.isEmpty else { return Plan() }
            let data: JSONValue = ["type": "Feature", "properties": [:],
                                   "geometry": ["type": "LineString", "coordinates": .array(geometry.map { .array($0.map(JSONValue.number)) })]]
            let round: JSONValue = ["line-cap": "round", "line-join": "round"]
            return Plan(sources: [(sourceId, ["type": "geojson", "data": data])], layers: [
                make("-case", ["type": "line", "source": .string(sourceId), "layout": round,
                               "paint": ["line-color": "#ffffff", "line-width": 8, "line-opacity": 0.8]]),
                make("-line", ["type": "line", "source": .string(sourceId), "layout": round,
                               "paint": ["line-color": .string(layer.color ?? "#2563eb"), "line-width": 4]]),
            ])
        case .collection:
            let places = context.collectionPlaces(layer)
            let features: [JSONValue] = places.map { place in
                ["type": "Feature", "geometry": ["type": "Point", "coordinates": [.number(place.coordinates.lng), .number(place.coordinates.lat)]],
                 "properties": ["id": .string(place.id), "iconColor": .string(context.color(place.look.color)),
                                "icon": .string(place.look.icon ?? "Bookmark"), "iconPack": .string(place.look.iconPack.rawValue)]]
            }
            var plan = Plan(sources: [(sourceId, ["type": "geojson", "data": ["type": "FeatureCollection", "features": .array(features)]])],
                            layers: [make("-circles", SavedPlaceDots.circles(sourceId, dark: context.dark)), make("-icons", SavedPlaceDots.icons(sourceId))])
            plan.images = Set(places.map { .glyph(icon: $0.look.icon ?? "Bookmark", pack: $0.look.iconPack.rawValue) })
            return plan
        case .people:
            let wanted = Set(layer.json["friendHandles"]?.arrayValue?.compactMap(\.stringValue) ?? [])
            let people = context.people().filter { wanted.isEmpty || wanted.contains($0.handle) }
            guard !people.isEmpty else { return Plan() }
            let features: [JSONValue] = people.map { person in
                ["type": "Feature", "geometry": ["type": "Point", "coordinates": [.number(person.position.lng), .number(person.position.lat)]],
                 "properties": ["handle": .string(person.handle), "name": .string(person.name),
                                "color": .string(context.color(PeopleColor.name(for: person.handle)))]]
            }
            let color: JSONValue = ["get", "color"]
            return Plan(sources: [(sourceId, ["type": "geojson", "data": ["type": "FeatureCollection", "features": .array(features)]])], layers: [
                make("-halo", ["type": "circle", "source": .string(sourceId), "paint": ["circle-color": color, "circle-radius": 11, "circle-opacity": 0.25]]),
                make("-dot", ["type": "circle", "source": .string(sourceId),
                              "paint": ["circle-color": color, "circle-radius": 6, "circle-stroke-width": 2, "circle-stroke-color": "#ffffff"]]),
                make("-label", ["type": "symbol", "source": .string(sourceId),
                                "layout": ["text-field": ["get", "name"], "text-size": 12, "text-anchor": "top", "text-offset": [0, 1], "text-optional": true],
                                "paint": ["text-color": "#111827", "text-halo-color": "#ffffff", "text-halo-width": 1.2]]),
            ])
        case nil:
            return Plan()
        }
    }

    static let emptyCollection: JSONValue = ["type": "FeatureCollection", "features": []]

    // MARK: Marks (`render/annotation-layers.ts`)

    private static let labelColors = (day: (text: "#1f2937", halo: "#ffffff", width: 1.2), night: (text: "#f9fafb", halo: "#0b1220", width: 1.5))
    private static let dashes: [String: JSONValue] = ["dashed": [2, 1.5], "dotted": [0.2, 1.8]]
    private static let selectedGlow: JSONValue = ["let", "rgba", ["to-rgba", ["to-color", ["get", "color"]]],
                                                  ["rgba", ["at", 0, ["var", "rgba"]], ["at", 1, ["var", "rgba"]], ["at", 2, ["var", "rgba"]], 0.35]]

    struct RunLayers: Equatable {
        var strokes: [(style: String, cap: String)] = []
        var shapes: [String] = []
        var fill = false, labels = false, texts = false, plates = false, notes = false

        static func == (a: RunLayers, b: RunLayers) -> Bool {
            a.strokes.map { "\($0.style)|\($0.cap)" } == b.strokes.map { "\($0.style)|\($0.cap)" } && a.shapes == b.shapes && a.fill == b.fill
                && a.labels == b.labels && a.texts == b.texts && a.plates == b.plates && a.notes == b.notes
        }
    }

    /// `runLayers`: which of the run's layers the marks in it need.
    static func runLayers(_ annotations: [CanvasAnnotation]) -> RunLayers {
        var needed = RunLayers()
        var strokeKeys = Set<String>()
        for annotation in annotations {
            let style = AnnotationStyle.resolve(annotation)
            if annotation.tool.isText {
                guard let label = annotation.label, !label.isEmpty else { continue }
                if annotation.tool == .note { needed.notes = true } else if style.textBackground == "plate" { needed.plates = true } else { needed.texts = true }
                continue
            }
            if annotation.tool == .pin {
                if !needed.shapes.contains(style.markerShape) { needed.shapes.append(style.markerShape) }
            } else if strokeKeys.insert("\(style.strokeStyle)|\(style.strokeCap)").inserted {
                needed.strokes.append((style.strokeStyle, style.strokeCap))
            }
            if annotation.tool.isArea { needed.fill = true }
            if let label = annotation.label, !label.isEmpty, annotation.labelVisible != false { needed.labels = true }
        }
        return needed
    }

    static func runPlan(_ annotations: [CanvasAnnotation], key: String, canvasId: String, scope: String, selected: String?, dark: Bool,
                        color: (String) -> String) -> Plan {
        guard !annotations.isEmpty else { return Plan() }
        let sourceId = scopedId(key, canvasId, scope, "-source")
        func id(_ suffix: String) -> String { scopedId(key, canvasId, scope, suffix) }
        func layer(_ suffix: String, _ configuration: [String: JSONValue]) -> Layer {
            var configuration = configuration
            configuration["id"] = .string(id(suffix))
            configuration["source"] = .string(sourceId)
            return Layer(id: id(suffix), configuration: configuration, visible: true)
        }
        let labels = dark ? labelColors.night : labelColors.day
        let needed = runLayers(annotations)
        var layers: [Layer] = []
        if needed.fill {
            layers.append(layer("-fill", ["type": "fill", "filter": ["==", ["geometry-type"], "Polygon"],
                                          "paint": ["fill-color": ["get", "fillColor"], "fill-opacity": ["get", "fillOpacity"]]]))
        }
        for (style, cap) in needed.strokes {
            var paint: [String: JSONValue] = ["line-color": ["get", "color"], "line-width": ["get", "strokeWidth"], "line-opacity": ["get", "strokeOpacity"]]
            if let dash = dashes[style] { paint["line-dasharray"] = dash }
            layers.append(layer("-stroke-\(style)-\(cap)", [
                "type": "line",
                "filter": ["all", ["!=", ["geometry-type"], "Point"], ["==", ["get", "strokeStyle"], .string(style)], ["==", ["get", "strokeCap"], .string(cap)]],
                "layout": ["line-cap": .string(cap), "line-join": "round"], "paint": .object(paint),
            ]))
        }
        if annotations.contains(where: { $0.id == selected }) {
            layers.append(layer("-selected", [
                "type": "circle",
                "filter": ["all", ["==", ["geometry-type"], "Point"], ["!=", ["get", "tool"], "text"], ["to-boolean", ["get", "selected"]]],
                "paint": ["circle-color": ["get", "color"], "circle-radius": 14, "circle-opacity": 0.25],
            ]))
        }
        for shape in needed.shapes {
            let filter: JSONValue = ["all", ["==", ["get", "tool"], "pin"], ["==", ["get", "markerShape"], .string(shape)]]
            let glyphLayout: JSONValue = [
                "icon-pitch-alignment": "viewport", "icon-rotation-alignment": "viewport", "icon-allow-overlap": true, "icon-ignore-placement": true,
                "icon-image": shape == "disc" ? SavedPlaceDots.glyphImage : ["get", "markerImage"],
                "icon-size": ["*", .number(shape == "disc" ? SavedPlaceDots.iconSize : 1), ["/", ["get", "markerSize"], .number(SavedPlaceDots.radius.full)]],
            ]
            if shape == "disc" {
                layers.append(layer("-pins-\(shape)", [
                    "type": "circle", "filter": filter,
                    "paint": ["circle-pitch-alignment": "viewport", "circle-pitch-scale": "viewport", "circle-color": ["get", "iconColor"],
                              "circle-radius": ["get", "markerSize"], "circle-stroke-width": 1.5, "circle-stroke-color": .string(SavedPlaceDots.contrast(dark))],
                ]))
                layers.append(layer("-pins-\(shape)-glyph", ["type": "symbol", "filter": filter, "layout": glyphLayout, "paint": ["icon-opacity": 1]]))
            } else {
                layers.append(layer("-pins-\(shape)", ["type": "symbol", "filter": filter, "layout": glyphLayout, "paint": ["icon-opacity": 1]]))
            }
        }
        if needed.labels {
            layers.append(layer("-labels", [
                "type": "symbol",
                "filter": ["all", ["!=", ["get", "label"], ""], ["!", ["in", ["get", "tool"], ["literal", ["text", "note"]]]]],
                "layout": [
                    "text-field": ["get", "label"], "text-size": ["get", "labelSize"],
                    "text-anchor": ["match", ["get", "labelPosition"], "top", "bottom", "bottom", "top", "left", "right", "right", "left", "center"],
                    "text-offset": ["match", ["get", "labelPosition"], "top", ["literal", [0, -1.1]], "bottom", ["literal", [0, 1.1]],
                                    "left", ["literal", [-1.1, 0]], "right", ["literal", [1.1, 0]], ["literal", [0, 0]]],
                    "text-optional": true,
                ],
                "paint": ["text-color": .string(labels.text), "text-halo-color": .string(labels.halo), "text-halo-width": .number(labels.width)],
            ]))
        }
        if needed.notes {
            layers.append(layer("-note-anchors", ["type": "circle", "filter": ["==", ["get", "tool"], "note"],
                                                  "paint": ["circle-color": ["get", "color"], "circle-radius": 3.5, "circle-stroke-width": 1.5,
                                                            "circle-stroke-color": "#ffffff"]]))
        }
        if needed.texts { layers.append(layer("-texts", textLayer(.bare))) }
        if needed.plates { layers.append(layer("-text-plates", textLayer(.plate))) }
        if needed.notes { layers.append(layer("-notes", textLayer(.note))) }

        var images = Set<Image>()
        for annotation in annotations where annotation.tool == .pin {
            let shape = annotation.markerShape ?? "disc"
            let icon = AnnotationStyle.glyph(annotation)
            images.insert(shape == "disc" ? .glyph(icon: icon, pack: "lucide")
                                          : .marker(shape: shape, icon: icon, color: color(annotation.color ?? AnnotationStyle.defaultColor)))
        }
        for plate in AnnotationText.plates(annotations, color: color, dark: dark) { images.insert(.plate(plate)) }
        let data = AnnotationFeatures.collection(annotations, selected: selected, color: color, dark: dark)
        return Plan(sources: [(sourceId, ["type": "geojson", "data": data])], layers: layers, images: images)
    }

    private enum TextKind { case bare, plate, note }

    private static func textLayer(_ kind: TextKind) -> [String: JSONValue] {
        let note = kind == .note
        var layout: [String: JSONValue] = [
            "text-field": ["get", "label"], "text-size": ["get", "labelSize"], "text-max-width": note ? 14 : 18,
            "text-justify": note ? "left" : "center", "text-line-height": 1.3, "text-anchor": note ? "bottom-left" : "center",
            "text-offset": note ? [0.2, -0.9] : [0, 0], "text-allow-overlap": true, "text-ignore-placement": true,
        ]
        if kind != .bare {
            layout["icon-image"] = ["get", "plateImage"]
            layout["icon-text-fit"] = "both"
            layout["icon-text-fit-padding"] = note ? [8, 10, 8, 10] : [3, 7, 3, 7]
            layout["icon-allow-overlap"] = true
            layout["icon-ignore-placement"] = true
            layout["icon-anchor"] = note ? "bottom-left" : "center"
        }
        let filter: JSONValue = note ? ["==", ["get", "tool"], "note"]
            : ["all", ["==", ["get", "tool"], "text"], kind == .plate ? ["!=", ["get", "plateImage"], ""] : ["==", ["get", "plateImage"], ""]]
        let selected: JSONValue = ["to-boolean", ["get", "selected"]]
        return [
            "type": "symbol", "filter": ["all", ["!=", ["get", "label"], ""], filter], "layout": .object(layout),
            "paint": ["text-color": ["get", "textColor"], "text-halo-color": ["case", selected, selectedGlow, ["get", "haloColor"]],
                      "text-halo-width": ["case", selected, 4, ["get", "haloWidth"]], "text-halo-blur": ["case", selected, 2, 0]],
        ]
    }
}

/// The saved-place dot and glyph (`BOOKMARKS_CIRCLES_LAYER_CONFIG`, `BOOKMARKS_ICONS_LAYER_CONFIG`) as style JSON.
nonisolated enum SavedPlaceDots {
    static let zoom = (hidden: 10.0, min: 10.5, collapsed: 13.5, marker: 14.0, full: 15.0)
    static let radius = (min: 1.0, collapsed: 2.5, marker: 6.0, full: 9.5)
    static let glyphImage: JSONValue = ["concat", "bm-", ["get", "iconPack"], "-", ["get", "icon"]]
    static var iconSize: Double { glyphSize(radius: radius.full) }

    static func glyphSize(radius: Double) -> Double { ((radius * 2 * 0.57) / 24 * 1000).rounded() / 1000 }
    static func contrast(_ dark: Bool) -> String { dark ? "#0D0D0D" : "#FFFFFF" }

    private static func ramp(_ stops: [(Double, Double)]) -> JSONValue {
        .array(["interpolate", ["linear"], ["zoom"]] + stops.flatMap { [JSONValue.number($0.0), .number($0.1)] })
    }

    static func circles(_ source: String, dark: Bool) -> [String: JSONValue] {
        let opacity = ramp([(zoom.hidden, 0), (zoom.min, 1)])
        return ["type": "circle", "source": .string(source), "minzoom": .number(zoom.hidden), "paint": [
            "circle-color": ["get", "iconColor"],
            "circle-radius": ramp([(zoom.min, radius.min), (zoom.collapsed, radius.collapsed), (zoom.marker, radius.marker), (zoom.full, radius.full)]),
            "circle-stroke-width": ramp([(zoom.collapsed, 0.5), (zoom.full, 1.5)]), "circle-opacity": opacity, "circle-stroke-opacity": opacity,
            "circle-stroke-color": .string(contrast(dark)), "circle-pitch-alignment": "viewport", "circle-pitch-scale": "viewport",
        ]]
    }

    static func icons(_ source: String) -> [String: JSONValue] {
        ["type": "symbol", "source": .string(source), "minzoom": .number(zoom.collapsed),
         "layout": ["icon-pitch-alignment": "viewport", "icon-rotation-alignment": "viewport", "icon-allow-overlap": true, "icon-ignore-placement": true,
                    "icon-image": glyphImage,
                    "icon-size": ramp([(zoom.collapsed, glyphSize(radius: radius.collapsed)), (zoom.marker, glyphSize(radius: radius.marker)),
                                       (zoom.full, glyphSize(radius: radius.full))])],
         "paint": ["icon-opacity": ramp([(zoom.collapsed, 0), (zoom.marker, 1)])]]
    }
}
