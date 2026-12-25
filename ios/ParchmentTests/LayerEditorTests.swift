import Foundation
@testable import Parchment
import Testing
import ParchmentKit

private func json(_ text: String) -> JSONValue { try! JSONValue(data: Data(text.utf8)) }

private let rasterRow: [String: JSONValue] = json("""
{ "name": "Aerial", "type": "custom", "engine": ["maplibre"],
  "configuration": { "id": "aerial", "type": "raster", "slot": "bottom", "paint": { "raster-opacity": 0.8 },
    "source": { "id": "aerial-source", "type": "raster", "tiles": ["https://t/{z}/{x}/{y}.png"], "tileSize": 512, "bounds": [0, 0, 1, 1] } } }
""").objectValue!

private func named(_ draft: LayerDraft, _ name: String = "Trails") -> LayerDraft {
    var draft = draft
    draft.name = name
    return draft
}

struct LayerDraftTests {
    @Test func readsTheSourceOutOfTheConfiguration() {
        let draft = LayerDraft(layer: rasterRow)
        #expect(draft.source.kind == "raster" && draft.source.mode == "tiles" && draft.source.tileSize == 512)
        #expect(draft.engines == ["maplibre"])
        #expect(draft.extra["slot"] == .string("bottom"))
        #expect(draft.source.extra["bounds"] != nil)
    }

    @Test func roundTripsALayerWithoutLosingAnything() {
        let draft = LayerDraft(layer: rasterRow)
        #expect(draft.configuration == rasterRow["configuration"]?.objectValue)
    }

    @Test func tellsInlineGeoJsonFromAUrl() {
        let inline = LayerDraft(layer: ["configuration": json(#"{ "type": "circle", "source": { "type": "geojson", "data": { "type": "FeatureCollection", "features": [] } } }"#)])
        #expect(inline.source.mode == "inline")
        let remote = LayerDraft(layer: ["configuration": json(#"{ "type": "circle", "source": { "type": "geojson", "data": "https://x/data.geojson" } }"#)])
        #expect(remote.source.mode == "url" && remote.source.url == "https://x/data.geojson")
        let tilejson = LayerDraft(layer: ["configuration": json(#"{ "type": "fill", "source": { "type": "vector", "url": "https://x/tiles.json" } }"#)])
        #expect(tilejson.source.mode == "tilejson")
    }

    @Test func dropsEmptyBagsAndTrimsBlankTiles() {
        var draft = named(LayerDraft.new())
        draft.source.tiles = ["https://t/{zoom}/{x}/{y}.png", "  "]
        let configuration = draft.configuration
        #expect(configuration["paint"] == nil && configuration["layout"] == nil)
        #expect(configuration["source"]?["tiles"] == .array([.string("https://t/{z}/{x}/{y}.png")]))
    }

    @Test func writesSourceLayerOnlyForVector() {
        var draft = named(LayerDraft.new("geojson"))
        draft.sourceLayer = "roads"
        #expect(draft.configuration["source-layer"] == nil)
        draft.setSourceKind("vector")
        #expect(draft.configuration["source-layer"] == .string("roads"))
    }

    @Test func validatesInTheOrderWorthJumpingTo() {
        #expect(LayerDraft.new().issues.map(\.message) == ["nameRequired", "tilesRequired"])
        var draft = named(LayerDraft.new())
        draft.source.tiles = ["https://t/tile.png"]
        #expect(draft.issues.map(\.message) == ["tileTemplate"])
        draft.source.tiles = ["https://wms/?bbox={bbox-epsg-3857}"]
        #expect(draft.issues.isEmpty)
        draft.type = LayerDraft.imagery
        draft.setSourceKind("vector")
        #expect(draft.issues.map(\.message) == ["urlRequired", "imageryNeedsRaster", "sourceLayerRequired"])
    }

    @Test func rejectsBrokenGeoJsonAndABackwardsZoomRange() {
        var draft = named(LayerDraft.new("geojson"))
        draft.source.mode = "inline"
        draft.source.data = "{ nope"
        draft.minzoom = 10
        draft.maxzoom = 4
        #expect(draft.issues.map(\.message) == ["invalidGeoJson", "zoomRange"])
        #expect(draft.configuration["source"]?["data"]?["type"] == .string("FeatureCollection"))
    }

    @Test func derivesIdsFromTheNameAndKeepsSetOnes() {
        let draft = named(LayerDraft.new(), "Bike Lanes (2024)").withGeneratedIds(seed: "layer-1")
        #expect(draft.layerId == "bike-lanes-2024" && draft.source.id == "bike-lanes-2024-source")
        var set = named(LayerDraft.new())
        set.layerId = "mine"
        #expect(set.withGeneratedIds(seed: "s").layerId == "mine")
        #expect(named(LayerDraft.new(), "日本").withGeneratedIds(seed: "layer-9").layerId == "layer-9")
    }

    @Test func pastedGeoJsonPicksItsRendererUntilStyled() {
        var draft = LayerDraft.new("geojson")
        draft.setGeoJson(#"{ "type": "LineString", "coordinates": [[0, 0], [1, 1]] }"#)
        #expect(draft.kind == "line")
        draft.paint = ["line-width": .number(3)]
        draft.setGeoJson(#"{ "type": "Point", "coordinates": [0, 0] }"#)
        #expect(draft.kind == "line")
    }

    @Test func keepsImageryOutOfTheLayerMenuAndKeepsAnEngine() {
        var draft = named(LayerDraft.new(type: LayerDraft.imagery))
        #expect(draft.layerFields["showInLayerSelector"] == .bool(false))
        draft.setEngine("mapbox", false)
        draft.setEngine("maplibre", false)
        #expect(draft.engines == ["maplibre"])
    }
}

struct StyleCatalogueTests {
    @Test func loadsTheExportedCatalogue() {
        let catalogue = StyleCatalogue.shared
        #expect(catalogue.layerKinds(for: "geojson").first == "circle")
        #expect(catalogue.sections("line") == ["stroke", "shape", "position"])
        #expect(catalogue.properties("fill", section: "fill").first?.key == "fill-color")
    }

    @Test func tellsExpressionsFromPlainValues() {
        #expect(StyleCatalogue.isExpression(json(#"["get", "width"]"#)))
        #expect(StyleCatalogue.isExpression(json(#"{ "stops": [[0, 1]] }"#)))
        #expect(!StyleCatalogue.isExpression(json("[2, 1]")) && !StyleCatalogue.isExpression(.number(1)) && !StyleCatalogue.isExpression(nil))
    }

    @Test func infersTheRendererByMajority() {
        #expect(StyleCatalogue.inferLayerKind(json(#"{ "type": "MultiPolygon", "coordinates": [] }"#)) == "fill")
        #expect(StyleCatalogue.inferLayerKind(json("""
        { "features": [{ "geometry": { "type": "Point" } }, { "geometry": { "type": "LineString" } }, { "geometry": { "type": "Point" } }] }
        """)) == "circle")
        #expect(StyleCatalogue.inferLayerKind(json(#"{ "type": "GeometryCollection", "geometries": [{ "type": "LineString" }] }"#)) == "line")
        #expect(StyleCatalogue.inferLayerKind(json(#"{ "features": [] }"#)) == nil)
    }
}

struct StyleImportTests {
    private let style = """
    { "name": "Outdoors", "sources": { "osm": { "type": "vector", "url": "mapbox://mapbox.streets" }, "dem": { "type": "raster-dem", "tiles": ["https://d/{z}/{x}/{y}"] } },
      "layers": [{ "id": "bg", "type": "background" },
                 { "id": "roads", "type": "line", "source": "osm", "source-layer": "road", "layout": { "text-font": ["Open Sans"] } },
                 { "id": "relief", "type": "hillshade", "source": "dem" },
                 { "id": "orphan", "type": "fill", "source": "gone", "paint": { "fill-pattern": "dots" } }] }
    """

    @Test func listsLayersSkipsTheBackgroundAndInlinesSources() throws {
        let parsed = try StyleImport.parse(style)
        #expect(parsed.name == "Outdoors" && !parsed.singleLayer)
        #expect(parsed.candidates.map(\.id) == ["roads", "relief", "orphan"])
        #expect(parsed.candidates[1].configuration["source"]?["id"] == .string("dem"))
    }

    @Test func warnsAboutWhatDoesNotTravel() throws {
        let candidates = try StyleImport.parse(style).candidates
        #expect(candidates[0].warnings == ["mapboxProtocol", "customFont"])
        #expect(candidates[2].warnings == ["missingSource", "spriteImage"])
        #expect(!candidates[2].importable && candidates[1].importable)
    }

    @Test func acceptsASingleLayerAndRejectsTheRest() throws {
        #expect(try StyleImport.parse(#"{ "id": "x", "type": "line" }"#).singleLayer)
        #expect(throws: StyleImport.ParseError(key: "invalidJson")) { try StyleImport.parse("nope") }
        #expect(throws: StyleImport.ParseError(key: "notAStyle")) { try StyleImport.parse(#"{ "foo": 1 }"#) }
        #expect(throws: StyleImport.ParseError(key: "noLayers")) { try StyleImport.parse(#"{ "layers": [{ "type": "background" }] }"#) }
    }

    @Test func keepsTheStylesOwnLayerId() throws {
        let draft = StyleImport.draft(try StyleImport.parse(style).candidates[0])
        #expect(draft.layerId == "roads" && draft.sourceLayer == "road" && draft.source.kind == "vector")
    }
}
