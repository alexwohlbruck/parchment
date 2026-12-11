import Foundation
import ParchmentKit

/// The canvas document (`server/src/types/canvas.types.ts`), held as its JSON tree so fields the app doesn't know
/// survive a save. Each item keeps its own object and the accessors read and write through it.
nonisolated struct CanvasBody: Equatable, Sendable {
    private(set) var json: [String: JSONValue]

    /// `cloneCanvasBody`: older bodies gain the `annotations` bucket, and every body a `layers` list.
    init(_ json: [String: JSONValue]) {
        var json = json
        if json["layers"]?.arrayValue == nil { json["layers"] = .array([]) }
        if json["annotations"]?.arrayValue == nil { json["annotations"] = .array([]) }
        self.json = json
    }

    static let empty = CanvasBody([:])

    var layers: [CanvasLayer] {
        get { (json["layers"]?.arrayValue ?? []).compactMap(\.objectValue).map(CanvasLayer.init) }
        set { json["layers"] = .array(newValue.map { .object($0.json) }) }
    }

    var annotations: [CanvasAnnotation] {
        get { (json["annotations"]?.arrayValue ?? []).compactMap(\.objectValue).map(CanvasAnnotation.init) }
        set { json["annotations"] = .array(newValue.map { .object($0.json) }) }
    }

    var groups: [CanvasGroup] {
        get { (json["groups"]?.arrayValue ?? []).compactMap(\.objectValue).map(CanvasGroup.init) }
        set { json["groups"] = .array(newValue.map { .object($0.json) }) }
    }

    /// The one stack, bottom first; absent on bodies saved before layers and marks shared it.
    var order: [String]? {
        get { json["order"]?.stringArrayValue }
        set { json["order"] = newValue.map { .array($0.map(JSONValue.string)) } }
    }

    var camera: CanvasCamera? {
        get { json["camera"].flatMap(CanvasCamera.init) }
        set { json["camera"] = newValue?.json }
    }

    var mapSettings: [String: Bool]? {
        get { json["mapSettings"]?.objectValue?.compactMapValues(\.boolValue) }
        set { json["mapSettings"] = newValue.map { .object($0.mapValues(JSONValue.bool)) } }
    }

    // MARK: Edits (`canvas-body.ts`): each returns a new body

    func patchingAnnotation(_ id: String, _ patch: (inout CanvasAnnotation) -> Void) -> CanvasBody {
        var next = self
        next.annotations = annotations.map { annotation in
            guard annotation.id == id else { return annotation }
            var patched = annotation
            patch(&patched)
            return patched
        }
        return next
    }

    func removingAnnotation(_ id: String) -> CanvasBody {
        var next = self
        next.annotations = annotations.filter { $0.id != id }
        return CanvasStack.remove(next, id)
    }

    func patchingLayer(_ id: String, _ patch: (inout CanvasLayer) -> Void) -> CanvasBody {
        var next = self
        next.layers = layers.map { layer in
            guard layer.id == id else { return layer }
            var patched = layer
            patch(&patched)
            return patched
        }
        return next
    }

    func removingLayer(_ id: String) -> CanvasBody {
        var next = self
        next.layers = layers.filter { $0.id != id }
        return CanvasStack.remove(next, id)
    }

    func patchingGroup(_ id: String, _ patch: (inout CanvasGroup) -> Void) -> CanvasBody {
        var next = self
        next.groups = groups.map { group in
            guard group.id == id else { return group }
            var patched = group
            patch(&patched)
            return patched
        }
        return next
    }

    /// Files something new where the user is working, opening a folded destination on the way.
    func filing(_ id: String, in destination: String?) -> CanvasBody {
        let filed = CanvasStack.add(self, id, to: destination)
        guard let destination else { return filed }
        return filed.patchingGroup(destination) { $0.collapsed = false }
    }

    func adding(_ layer: CanvasLayer, in destination: String?) -> CanvasBody {
        var next = self
        next.layers = layers + [layer]
        return next.filing(layer.id, in: destination)
    }

    func adding(_ annotation: CanvasAnnotation, in destination: String?) -> CanvasBody {
        var next = self
        next.annotations = annotations + [annotation]
        return next.filing(annotation.id, in: destination)
    }

    func adding(_ group: CanvasGroup, in destination: String?) -> CanvasBody {
        var next = self
        next.groups = groups + [group]
        return next.filing(group.id, in: destination)
    }

    func setting(mapSettings: [String: Bool]?) -> CanvasBody {
        var next = self
        next.mapSettings = mapSettings
        return next
    }

    /// Absent means the canvas opens fitted to whatever is on it.
    func setting(camera: CanvasCamera?) -> CanvasBody {
        var next = self
        next.camera = camera
        return next
    }

    /// `newCanvasId`: `cl` a layer, `cg` a group, `an` a mark, then 8 base-36 characters.
    static func newId(_ kind: String) -> String {
        let alphabet = Array("0123456789abcdefghijklmnopqrstuvwxyz")
        return kind + "-" + String((0..<8).map { _ in alphabet.randomElement()! })
    }
}

nonisolated struct CanvasCamera: Equatable, Sendable {
    var center: Coordinates
    var zoom: Double
    var bearing: Double?
    var pitch: Double?

    init(center: Coordinates, zoom: Double, bearing: Double? = nil, pitch: Double? = nil) {
        self.center = center
        self.zoom = zoom
        self.bearing = bearing
        self.pitch = pitch
    }

    init?(_ json: JSONValue) {
        guard let center = json["center"]?.arrayValue?.compactMap(\.numberValue), center.count == 2, let zoom = json["zoom"]?.numberValue else { return nil }
        self.init(center: Coordinates(lat: center[1], lng: center[0]), zoom: zoom, bearing: json["bearing"]?.numberValue, pitch: json["pitch"]?.numberValue)
    }

    var json: JSONValue {
        var object: [String: JSONValue] = ["center": .array([.number(center.lng), .number(center.lat)]), "zoom": .number(zoom)]
        if let bearing { object["bearing"] = .number(bearing) }
        if let pitch { object["pitch"] = .number(pitch) }
        return .object(object)
    }
}

/// One of a canvas's layers, a union on `kind`.
nonisolated struct CanvasLayer: Equatable, Sendable, Identifiable {
    enum Kind: String, Sendable { case style, library, collection, data, route, people }

    var json: [String: JSONValue]

    init(_ json: [String: JSONValue]) { self.json = json }

    var id: String { json["id"]?.stringValue ?? "" }
    var kind: Kind? { json["kind"]?.stringValue.flatMap(Kind.init) }
    var visible: Bool {
        get { json["visible"]?.boolValue ?? true }
        set { json["visible"] = .bool(newValue) }
    }
    /// The canvas's own word for it; borrowed kinds without one show their source's name.
    var name: String? {
        get { json["name"]?.stringValue }
        set { json["name"] = newValue.map(JSONValue.string) }
    }
    var layerId: String? { json["layerId"]?.stringValue }
    var collectionId: String? { json["collectionId"]?.stringValue }
    var routeId: String? { json["routeId"]?.stringValue }
    var color: String? { json["color"]?.stringValue }
    var icon: String? { json["icon"]?.stringValue }
    var iconColor: String? { json["iconColor"]?.stringValue }
    var configuration: [String: JSONValue]? { json["configuration"]?.objectValue }
    var render: String { json["render"]?.stringValue ?? "points" }
    var data: JSONValue? { json["data"] }
    var url: String? { json["url"]?.stringValue }
    var style: [String: JSONValue]? { json["style"]?.objectValue }
    var features: [JSONValue] { data?["features"]?.arrayValue ?? [] }
}

/// The drawing tools.
nonisolated enum AnnotationTool: String, Sendable, CaseIterable {
    case pin, line, route, polygon, rectangle, circle, isochrone, doodle, text, note

    var isText: Bool { self == .text || self == .note }
    var isArea: Bool { [.polygon, .rectangle, .circle, .isochrone].contains(self) }

    /// `TOOL_MINIMUM`: positions before the mark draws.
    var minimum: Int {
        switch self {
        case .pin, .isochrone, .text, .note: 1
        case .line, .route, .circle, .doodle: 2
        case .polygon, .rectangle: 3
        }
    }
}

/// A mark drawn straight onto the canvas.
nonisolated struct CanvasAnnotation: Equatable, Sendable, Identifiable {
    var json: [String: JSONValue]

    init(_ json: [String: JSONValue]) { self.json = json }

    var id: String { json["id"]?.stringValue ?? "" }
    var tool: AnnotationTool { json["tool"]?.stringValue.flatMap(AnnotationTool.init) ?? .pin }
    var positions: [[Double]] {
        get { (json["positions"]?.arrayValue ?? []).compactMap { $0.arrayValue?.compactMap(\.numberValue) }.filter { $0.count >= 2 } }
        set { json["positions"] = .array(newValue.map { .array($0.map(JSONValue.number)) }) }
    }

    /// Writes one field; nil removes it.
    mutating func set(_ key: String, _ value: JSONValue?) { json[key] = value }
    var radiusMeters: Double? { json["radiusMeters"]?.numberValue }
    var routedGeometry: [[Double]]? { json["routed"]?["geometry"]?.arrayValue?.compactMap { $0.arrayValue?.compactMap(\.numberValue) } }
    var routedMode: String? { json["routed"]?["mode"]?.stringValue }
    var isochroneRings: [[[Double]]]? {
        json["isochrone"]?["geometry"]?.arrayValue?.map { ring in (ring.arrayValue ?? []).compactMap { $0.arrayValue?.compactMap(\.numberValue) } }
    }
    var isochroneMinutes: Double? { json["isochrone"]?["minutes"]?.numberValue }
    var isochroneMode: String? { json["isochrone"]?["mode"]?.stringValue }
    var label: String? {
        get { json["label"]?.stringValue }
        set { json["label"] = newValue.map(JSONValue.string) }
    }
    var labelPosition: String? { json["labelPosition"]?.stringValue }
    var labelVisible: Bool? { json["labelVisible"]?.boolValue }
    var visible: Bool? { json["visible"]?.boolValue }
    var color: String? { json["color"]?.stringValue }
    var icon: String? { json["icon"]?.stringValue }
    var strokeWidth: Double? { json["strokeWidth"]?.numberValue }
    var strokeOpacity: Double? { json["strokeOpacity"]?.numberValue }
    var strokeStyle: String? { json["strokeStyle"]?.stringValue }
    var strokeCap: String? { json["strokeCap"]?.stringValue }
    var fillColor: String? { json["fillColor"]?.stringValue }
    var fillOpacity: Double? { json["fillOpacity"]?.numberValue }
    var markerSize: Double? { json["markerSize"]?.numberValue }
    var markerShape: String? { json["markerShape"]?.stringValue }
    var labelSize: Double? { json["labelSize"]?.numberValue }
    var textBackground: String? { json["textBackground"]?.stringValue }
}

/// A folder in the stack.
nonisolated struct CanvasGroup: Equatable, Sendable, Identifiable {
    var json: [String: JSONValue]

    init(_ json: [String: JSONValue]) { self.json = json }

    init(id: String, name: String) {
        json = ["id": .string(id), "name": .string(name), "visible": .bool(true), "children": .array([])]
    }

    var id: String { json["id"]?.stringValue ?? "" }
    var name: String {
        get { json["name"]?.stringValue ?? "" }
        set { json["name"] = .string(newValue) }
    }
    var visible: Bool {
        get { json["visible"]?.boolValue ?? true }
        set { json["visible"] = .bool(newValue) }
    }
    var collapsed: Bool {
        get { json["collapsed"]?.boolValue ?? false }
        set { json["collapsed"] = .bool(newValue) }
    }
    var children: [String] {
        get { json["children"]?.stringArrayValue ?? [] }
        set { json["children"] = .array(newValue.map(JSONValue.string)) }
    }
}
