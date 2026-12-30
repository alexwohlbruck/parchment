import Foundation
@testable import Parchment
import Testing
import ParchmentKit

private typealias W = RouteBody.Waypoint

struct RouteTrackTests {
    private let line: [[Double]] = [[0, 0], [0.01, 0], [0.02, 0]]
    private var distances: [Double] { RouteTrack.cumulativeDistances(line) }

    @Test func pointAlongInterpolatesAndClamps() {
        #expect(abs(RouteTrack.pointAlong(line, distances, distances[1] / 2)![0] - 0.005) < 1e-6)
        #expect(RouteTrack.pointAlong(line, distances, 1e9) == [0.02, 0])
        #expect(RouteTrack.pointAlong(line, distances, -5) == [0, 0])
    }

    @Test func sliceAlongKeepsInnerVerticesAndEnds() {
        let slice = RouteTrack.sliceAlong(line, distances, from: distances[1] / 2, to: distances[2] * 0.75)
        #expect(slice.count == 3)
        #expect(slice[1] == [0.01, 0])
    }

    @Test func routeEdgesOffsetAndScaleEachLeg() {
        let legs: [JSONValue] = [
            ["geometry": [[0, 0], [0.01, 0]], "distance": 1000, "edges": [["startDistance": 0, "endDistance": 1000, "surface": "paved"]]],
            ["geometry": [[0.01, 0], [0.02, 0]], "distance": 1000, "edges": [["startDistance": 0, "endDistance": 500, "surface": "gravel"]]],
        ]
        let along = RouteTrack.cumulativeDistances([[0, 0], [0.01, 0], [0.01, 0], [0.02, 0]])
        let edges = RouteTrack.routeEdges(legs, along)
        #expect(abs(edges[1].startDistance - along[1]) < 1e-3)
        #expect(abs(edges[1].endDistance - along[1] * 1.5) < 1e-3)
        #expect(RouteTrack.routeEdges(legs.map { ["geometry": $0["geometry"]!, "distance": 1000] }, along).isEmpty)
    }
}

struct ElevationProfileTests {
    private let ramp = (0...100).map { ElevationProfile.Point(distance: Double($0) * 10, elevation: $0 < 50 ? Double($0) * 0.5 : 25) }

    @Test func profileKeepsOnlyVerticesWithAnElevation() {
        let profile = ElevationProfile.profile([[0, 0], [0.001, 0], [0.002, 0]], elevation: [10, 20])
        #expect(profile.count == 2)
        #expect(profile[0] == .init(distance: 0, elevation: 10))
        #expect(ElevationProfile.profile([[0, 0]], elevation: nil).isEmpty)
    }

    @Test func domainPadsTwelvePercentAndFlatGetsABand() {
        #expect(ElevationProfile.domain([.init(distance: 0, elevation: 0), .init(distance: 1, elevation: 100)]) == (-12, 112))
        let flat = ElevationProfile.domain([.init(distance: 0, elevation: 50)])
        #expect(abs(flat.min - 47.6) < 1e-9 && abs(flat.max - 52.4) < 1e-9)
        #expect(ElevationProfile.domain([]) == (0, 100))
    }

    @Test func edgeIndexIsHalfOpen() {
        let edges = [RouteEdgeSegment(startDistance: 0, endDistance: 10), RouteEdgeSegment(startDistance: 10, endDistance: 25)]
        #expect(ElevationProfile.edgeIndex(edges, 0) == 0)
        #expect(ElevationProfile.edgeIndex(edges, 10) == 1)
        #expect(ElevationProfile.edgeIndex(edges, 25) == -1)
        #expect(ElevationProfile.edgeIndex([], 3) == -1)
    }

    @Test func runsStartOnThePreviousRunsLastPoint() {
        let data = [0.0, 5, 10, 15].map { ElevationProfile.Point(distance: $0, elevation: $0) }
        #expect(ElevationProfile.runs(data, edges: []).map(\.edgeIndex) == [-1])
        let runs = ElevationProfile.runs(data, edges: [RouteEdgeSegment(startDistance: 0, endDistance: 10),
                                                       RouteEdgeSegment(startDistance: 10, endDistance: 25)])
        #expect(runs.map { $0.points.map(\.distance) } == [[0, 5], [5, 10, 15]])
        #expect(ElevationProfile.runs(Array(data.prefix(1)), edges: []).isEmpty)
    }

    @Test func gradesReadTheClimbAndTheFlat() {
        let stretches = ElevationProfile.gradeStretches(ramp, length: 100)
        #expect(abs(stretches[1].grade - 5) < 0.5)
        #expect(abs(stretches.last!.grade) < 0.05)
        #expect(abs(ElevationProfile.maxGrade(ramp) - 5) < 0.5)
        #expect(ElevationProfile.maxGrade([.init(distance: 0, elevation: 0), .init(distance: 50, elevation: 10)]) == 0)
        #expect(ElevationProfile.range(ramp)! == (0, 25))
    }

    @Test func inclineReadsTheElevationOtherProfilesPassEdgesThrough() {
        let climb = (0...50).map { ElevationProfile.Point(distance: Double($0) * 10, elevation: Double($0) * 0.5) }
        let edges = [RouteEdgeSegment(startDistance: 0, endDistance: 500, surface: "gravel", averageSlope: 31)]
        let incline = ElevationProfile.edges(for: .incline, edges: edges, data: climb)
        #expect(incline.count > 1)
        #expect(abs(incline[1].averageSlope! - 5) < 0.5)
        #expect(ElevationProfile.edges(for: .surface, edges: edges, data: climb) == edges)
    }

    @Test func surfaceBreakdownGroupsByDistance() {
        let shares = SurfaceBreakdown.shares([
            RouteEdgeSegment(startDistance: 0, endDistance: 500, surface: "paved"),
            RouteEdgeSegment(startDistance: 500, endDistance: 700, surface: "paved_rough"),
            RouteEdgeSegment(startDistance: 700, endDistance: 900, surface: "gravel"),
            RouteEdgeSegment(startDistance: 900, endDistance: 950),
        ], total: 1000)
        #expect(shares.map(\.kind) == [.paved, .unpaved, .unknown])
        #expect(shares.map(\.distance) == [700, 200, 100])
        #expect(SurfaceBreakdown.shares([], total: 1000).isEmpty)
    }
}

struct RouteArrowsTests {
    private let a = W(lat: 0, lng: 0), b = W(lat: 0, lng: 1), c = W(lat: 1, lng: 1)

    @Test func retracedLegsGetOneTwoHeadedArrow() {
        let legs: [[[Double]]] = [[[0, 0], [1, 0]], [[1, 0], [1, 1]], [[1, 1], [1, 0]], [[1, 0], [0, 0]]]
        let pieces = RouteArrows.pieces(legs: legs, waypoints: [a, b, c, b, a], geometry: [])
        #expect(pieces.map(\.bidirectional) == [true, true])
        #expect(pieces.map(\.coordinates) == [legs[0], legs[1]])
    }

    @Test func withoutLegsTheWholeLineIsOneWay() {
        let pieces = RouteArrows.pieces(legs: [], waypoints: [a, b], geometry: [[0, 0], [1, 0]])
        #expect(pieces == [.init(coordinates: [[0, 0], [1, 0]], bidirectional: false)])
        #expect(RouteArrows.edgeKey(a, b) == RouteArrows.edgeKey(b, a))
    }
}

struct RouteParamsTests {
    private let metadata = CollectionMetadata(name: "Loop", icon: "Route", iconColor: "cobalt")
    private let body: JSONValue = ["waypoints": [], "geometry": [[0, 0], [1, 1]], "stats": ["distance": 1200, "duration": 900]]

    @Test func roundTripsThroughTheQueuePayload() {
        let params = RouteParams(mode: "cycling", scheme: .userE2ee, metadata: metadata, body: body)
        #expect(RouteParams(json: params.json) == params)
    }

    @Test func aShareableLocalRowShowsItsStatsAPrivateOneKeepsTheBodyInMemory() {
        let shareable = RouteParams(mode: "walking", scheme: .serverKey, metadata: metadata, body: body).local(id: "offline-1", now: "t")
        #expect(shareable.distance == 1200)
        #expect(shareable.name == "Loop")
        let sealed = RouteParams(mode: "walking", scheme: .userE2ee, metadata: metadata, body: body).local(id: "offline-2", now: "t")
        #expect(sealed.row["body"] == nil)
        #expect(sealed.body?["geometry"] != nil)
    }
}

struct LayerBoundsTests {
    @Test func worldSizedOrBrokenBoundsAreUnknown() {
        #expect(LayerBounds.fromBbox([-180, -85, 180, 85]) == nil)
        #expect(LayerBounds.fromBbox([1, 2, 3]) == nil)
        #expect(LayerBounds.fromBbox([-81, 35, -80, 36]) == PlaceGeometry.Bounds(minLat: 35, minLng: -81, maxLat: 36, maxLng: -80))
    }

    @Test func resolvesInlineDataCornersAndURLs() {
        let inline: [String: JSONValue] = ["type": "geojson", "data": ["type": "FeatureCollection", "features": [
            ["type": "Feature", "geometry": ["type": "LineString", "coordinates": [[-81, 35], [-80, 36]]]],
        ]]]
        #expect(LayerBounds.resolve(inline) == .known(PlaceGeometry.Bounds(minLat: 35, minLng: -81, maxLat: 36, maxLng: -80)))
        #expect(LayerBounds.resolve(["type": "geojson", "data": "https://x.test/a.geojson"]) == .geoJson(URL(string: "https://x.test/a.geojson")!))
        #expect(LayerBounds.resolve(["type": "vector", "url": "https://x.test/tiles.json"]) == .tileJson(URL(string: "https://x.test/tiles.json")!))
        #expect(LayerBounds.resolve(["type": "raster", "tiles": ["https://x.test/{z}/{x}/{y}.png"]]) == .known(nil))
        #expect(LayerBounds.resolve(["type": "raster", "bounds": [-81, 35, -80, 36], "url": "https://x.test"]) != .tileJson(URL(string: "https://x.test")!))
    }

    @Test func dataKeyIgnoresHowTheDataIsDrawn() {
        var source = LayerDraft.Source()
        source.tiles = ["https://a/{z}/{x}/{y}.png"]
        var restyled = source
        restyled.attribution = "© Someone"
        restyled.tileSize = 512
        #expect(LayerBounds.sourceDataKey(source) == LayerBounds.sourceDataKey(restyled))
        restyled.tiles = ["https://b/{z}/{x}/{y}.png"]
        #expect(LayerBounds.sourceDataKey(source) != LayerBounds.sourceDataKey(restyled))
    }
}

struct CustomLayerDrawingTests {
    private func layer(_ id: String, configuration: JSONValue?, engines: [String] = [], type: String = "custom", visible: Bool = true) -> Layer {
        Layer(id: id, name: id, type: type, showInLayerSelector: true, visible: visible, order: 0, isSubLayer: false,
              configuration: configuration, isCustom: true, engines: engines)
    }

    @Test func drawsTheUsersLayersForThisEngine() {
        let config: JSONValue = ["id": "trails", "type": "line", "source": ["id": "trails-source", "type": "geojson", "data": "https://x.test"]]
        let library = LayerLibrary(layers: [
            layer("a", configuration: config, visible: false),
            layer("b", configuration: ["id": "mb", "type": "fill"], engines: ["mapbox"]),
            layer("c", configuration: ["id": "img", "type": "raster"], type: "imagery"),
            layer("d", configuration: nil),
        ])
        let drawn = OverlayLayers.custom(library, server: URL(string: "https://api.test")!)
        #expect(drawn.map(\.id) == ["trails"])
        #expect(drawn.first?.visible == false)
    }

    @Test func aCanvasStyleLayerIsAddedOrReplaced() {
        let fields: [String: JSONValue] = ["name": "Trails", "icon": "Route", "visible": true, "configuration": ["id": "trails"], "engine": ["maplibre"]]
        let layer = CanvasStyleLayer.make(id: "cl1", fields: fields)
        let body = CanvasStyleLayer.upsert(layer, into: ["layers": [["id": "x", "kind": "data"]]])
        #expect(body["layers"]?.arrayValue?.count == 2)
        #expect(CanvasStyleLayer.find("cl1", in: body)?["name"] == "Trails")
        let renamed = CanvasStyleLayer.make(id: "cl1", fields: fields.merging(["name": "Paths"]) { $1 })
        #expect(CanvasStyleLayer.upsert(renamed, into: body)["layers"]?.arrayValue?.count == 2)
        #expect(CanvasStyleLayer.find("x", in: body) == nil)
    }
}
