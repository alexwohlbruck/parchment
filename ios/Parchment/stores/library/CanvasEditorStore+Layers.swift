import Foundation
import ParchmentKit

/// 17e: adding layers, importing files and links, and a data layer's settings.
extension CanvasEditorStore {
    /// A new layer filed where the user is working, selected, and framed once it has something to frame.
    func add(_ layer: CanvasLayer) {
        edit(body.adding(layer, in: destination))
        selectedId = layer.id
        markFresh(layer.id)
        fit(layer)
    }

    func addBorrowed(_ kind: CanvasLayer.Kind, _ sourceId: String) {
        add(CanvasImport.borrowed(kind, sourceId))
    }

    /// Everyone sharing their location with the user, live (22b).
    func addPeople() {
        add(CanvasLayer(["id": .string(CanvasBody.newId("cl")), "kind": .string(CanvasLayer.Kind.people.rawValue), "visible": true]))
    }

    func addSource(_ source: CanvasImport.Source) {
        add(CanvasImport.layer(for: source, name: t(source.nameKey)))
    }

    /// An imported file or link: marks come back as marks, the rest becomes one data layer named after the file.
    func addImport(_ result: GeoRead.Result) {
        let (next, layerId) = CanvasImport.add(result.collection, name: GeoRead.baseName(result.filename), format: result.format.rawValue,
                                               to: body, in: destination)
        edit(next)
        if let layerId, let layer = body.layers.first(where: { $0.id == layerId }) {
            selectedId = layerId
            markFresh(layerId)
            fit(layer)
        } else if let bounds = GeoJSONBounds.of(result.collection["features"]?.arrayValue ?? []) {
            map.map?.fit(bounds)
        }
    }

    /// `fitToLayer`: inline data, a collection's places or a route's path.
    func fit(_ layer: CanvasLayer) {
        let bounds: [Double]? = switch layer.kind {
        case .data: GeoJSONBounds.of(layer.features)
        case .route: routeBounds(layer.routeId)
        case .collection:
            layer.collectionId.flatMap { id in
                GeoJSONBounds.of(SavedPlaces.places(bookmarks: BookmarksStore.shared.bookmarks, points: PrivatePointsStore.shared.points,
                                                    visibility: SavedPlaces.Visibility(enabled: true, collectionIds: [id]),
                                                    collections: CollectionsStore.shared.byId)
                    .map { ["type": "Point", "coordinates": [.number($0.coordinates.lng), .number($0.coordinates.lat)]] })
            }
        default: nil
        }
        if let bounds { map.map?.fit(bounds) }
    }

    private func routeBounds(_ id: String?) -> [Double]? {
        guard let id, let route = RoutesStore.shared.route(id), let line = RouteEnvelope.body(route)?.geometry, line.count >= 2 else { return nil }
        return GeoJSONBounds.of([["type": "LineString", "coordinates": .array(line.map { .array($0.map(JSONValue.number)) })]])
    }

    func setDataStyle(_ id: String, _ style: [String: JSONValue]) {
        edit(body.patchingLayer(id) { $0.json["style"] = .object(style) })
    }

    func setRender(_ id: String, _ render: String) {
        edit(body.patchingLayer(id) { layer in
            layer.json["render"] = .string(render)
            var style = layer.style ?? [:]
            if render == "heatmap" { style["colorBy"] = nil; style["sizeBy"] = nil }
            if render != "points" { style["cluster"] = nil; style["sizeBy"] = nil }
            layer.json["style"] = .object(style)
        })
    }

    /// Frames a feature of a data layer, from its attribute table, and shows its properties.
    func pick(feature: JSONValue) {
        guard let anchor = AttributeTable.anchor(feature) else { return }
        map.map?.fit(anchor.bounds)
        let inspected = CanvasInspection.inspect(feature["properties"]?.objectValue ?? [:], yes: String(localized: "canvases.inspect.yes"),
                                                 no: String(localized: "canvases.inspect.no"))
        showCallout(inspected, at: anchor.center)
    }
}
