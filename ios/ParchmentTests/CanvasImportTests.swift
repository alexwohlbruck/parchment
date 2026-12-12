import Foundation
import Testing
@testable import Parchment
import ParchmentKit

/// The web's `geo-read.test.ts`.
struct GeoReadTests {
    @Test func wrapsABareGeometryInACollection() throws {
        let result = try GeoRead.parse(#"{"type":"Point","coordinates":[1,2]}"#, filename: "a.geojson")
        #expect(result.collection["features"]?.arrayValue?.count == 1)
        #expect(result.format == .geojson)
    }

    @Test func rejectsWhatIsntGeoJson() {
        #expect(throws: GeoRead.ImportError(key: "notGeoJson")) { try GeoRead.parse("nope", filename: "a.json") }
        #expect(throws: GeoRead.ImportError(key: "unsupportedFormat")) { try GeoRead.parse("", filename: "a.shp") }
    }

    @Test func readsACsvWithLatitudeAndLongitude() throws {
        let csv = "name,lat,lng\nCafe,35.2,-80.8\n\"Bad, row\",x,y\n"
        let features = try GeoRead.parse(csv, filename: "cafes.csv").collection["features"]?.arrayValue ?? []
        #expect(features.count == 1)
        #expect(features[0]["properties"]?["name"]?.stringValue == "Cafe")
        #expect(features[0]["properties"]?["lat"] == nil)
        #expect(features[0]["geometry"]?["coordinates"] == [-80.8, 35.2])
    }

    @Test func csvErrors() {
        #expect(throws: GeoRead.ImportError(key: "csvNoCoordinates")) { try GeoRead.parse("a,b\n1,2", filename: "x.csv") }
        #expect(throws: GeoRead.ImportError(key: "csvEmpty")) { try GeoRead.parse("lat,lng", filename: "x.csv") }
        #expect(throws: GeoRead.ImportError(key: "csvNoRows")) { try GeoRead.parse("lat,lng\n200,1", filename: "x.csv") }
    }

    @Test func quotedFieldsKeepTheirCommasAndQuotes() {
        #expect(GeoRead.delimited("a,\"b, \"\"c\"\"\"\r\n1,2") == [["a", "b, \"c\""], ["1", "2"]])
    }

    @Test func readsWkt() {
        #expect(GeoRead.fromWkt("POINT (1 2)") == ["type": "Point", "coordinates": [1, 2]])
        #expect(GeoRead.fromWkt("LINESTRING Z (0 0 5, 1 1 6)")?["coordinates"] == [[0, 0, 5], [1, 1, 6]])
        #expect(GeoRead.fromWkt("POLYGON ((0 0, 1 0, 1 1, 0 0))")?["type"] == "Polygon")
        #expect(GeoRead.fromWkt("CIRCLE (1 2)") == nil)
    }

    @Test func readsKmlPlacemarks() throws {
        let kml = """
        <?xml version="1.0"?><kml xmlns="http://www.opengis.net/kml/2.2"><Document>
        <Placemark><name>Park</name><ExtendedData><Data name="kind"><value>green</value></Data></ExtendedData>
        <Point><coordinates>-80.8,35.2,0</coordinates></Point></Placemark>
        <Placemark><name>Walk</name><LineString><coordinates>-80.8,35.2 -80.7,35.3</coordinates></LineString></Placemark>
        </Document></kml>
        """
        let features = try GeoRead.parse(kml, filename: "a.kml").collection["features"]?.arrayValue ?? []
        #expect(features.count == 2)
        #expect(features[0]["properties"]?["kind"] == "green")
        #expect(features[1]["geometry"]?["type"] == "LineString")
    }

    @Test func readsGpxTracksAndWaypoints() throws {
        let gpx = """
        <gpx version="1.1"><wpt lat="35.2" lon="-80.8"><name>Start</name></wpt>
        <trk><name>Run</name><trkseg><trkpt lat="35.2" lon="-80.8"><ele>200</ele></trkpt><trkpt lat="35.3" lon="-80.7"/></trkseg></trk></gpx>
        """
        let features = try GeoRead.parse(gpx, filename: "a.gpx").collection["features"]?.arrayValue ?? []
        #expect(features.map { $0["geometry"]?["type"]?.stringValue } == ["LineString", "Point"])
        #expect(features[0]["geometry"]?["coordinates"]?.arrayValue?.first == [-80.8, 35.2, 200])
    }

    @Test func badXmlIsNamed() {
        #expect(throws: GeoRead.ImportError(key: "badGpx")) { try GeoRead.parse("<gpx>", filename: "a.gpx") }
    }

    @Test func tooLargeBeforeReading() {
        #expect(throws: GeoRead.ImportError(key: "tooLarge")) {
            try GeoRead.importData(Data(count: GeoRead.maxBytes + 1), filename: "a.geojson")
        }
    }
}

/// The web's `classify.test.ts` and `data-style-builders.test.ts`.
struct DataStyleBuilderTests {
    @Test func quantileAndEqualBreaks() {
        let values = (1...10).map(Double.init)
        #expect(Classify.breaks(values, method: "equal", classes: 3) == [1, 4, 7, 10])
        #expect(Classify.breaks(values, method: "quantile", classes: 2) == [1, 6, 10])
        #expect(Classify.breaks([5, 5], method: "jenks", classes: 3) == [5, 5])
    }

    @Test func jenksFindsTheGaps() {
        let breaks = Classify.breaks([1, 2, 3, 50, 51, 52, 100, 101], method: "jenks", classes: 3)
        #expect(breaks == [1, 50, 100, 101])
    }

    @Test func profilesKnowNumbersFromCategories() {
        let features: [JSONValue] = (0..<10).map { i in ["properties": ["population": .number(Double(i * 100)), "kind": .string(i % 2 == 0 ? "a" : "b")]] }
        let profiles = PropertyProfile.profiles(features)
        let population = profiles.first { $0.name == "population" }!, kind = profiles.first { $0.name == "kind" }!
        #expect(population.numeric && population.isGraduatable(10))
        #expect(!kind.numeric && kind.isCategorical(10))
    }

    @Test func autoStyleSizesPointsByAMeasureAndColoursByACategory() {
        let features: [JSONValue] = (0..<10).map { i in ["properties": ["population": .number(Double(i * 100)), "kind": .string(i % 2 == 0 ? "a" : "b")]] }
        let style = DataStyleBuilders.autoStyle(features, render: "points", base: DataStyleBuilders.defaultStyle("points"))
        #expect(style["sizeBy"]?["property"] == "population")
        #expect(style["colorBy"]?["property"] == "kind")
        let shapes = DataStyleBuilders.autoStyle(features, render: "shapes", base: DataStyleBuilders.defaultStyle("shapes"))
        #expect(shapes["colorBy"]?["kind"] == "value")
    }

    @Test func inferRenderPrefersShapes() {
        #expect(DataStyleBuilders.inferRender(["Polygon": 2, "Point": 2]) == "shapes")
        #expect(DataStyleBuilders.inferRender(["LineString": 1]) == "lines")
        #expect(DataStyleBuilders.inferRender([:]) == "points")
    }

    @Test func sequentialRampsSkipTheirPalestEnd() {
        let colors = ValueRamps.sample(ValueRamps.find("blues"), 3)
        #expect(colors.count == 3 && colors.last == "#08306b" && colors.first != "#f7fbff")
    }
}

/// The import half of the web's `canvas-geo.test.ts`, and `attribute-table.test.ts`.
struct CanvasImportTests {
    @Test func marksExportedFromParchmentComeBackAsMarks() {
        let collection: JSONValue = ["type": "FeatureCollection", "features": [
            ["type": "Feature", "geometry": ["type": "Point", "coordinates": [1, 2]],
             "properties": ["parchment": .string(#"{"id":"an-old","tool":"pin","positions":[[1,2]]}"#)]],
            ["type": "Feature", "geometry": ["type": "Point", "coordinates": [3, 4]], "properties": ["name": "Cafe"]],
        ]]
        let (body, layerId) = CanvasImport.add(collection, name: "cafes", format: "geojson", to: .empty, in: nil)
        #expect(body.annotations.count == 1)
        #expect(body.annotations[0].id != "an-old")
        #expect(body.layers.first?.id == layerId)
        #expect(body.layers.first?.features.count == 1)
        #expect(body.layers.first?.render == "points")
    }

    @Test func aRouteTakesItsPathFromTheGeometry() {
        let feature: JSONValue = ["type": "Feature", "geometry": ["type": "LineString", "coordinates": [[0, 0], [1, 1]]],
                                  "properties": ["parchment": ["tool": "route", "positions": [[0, 0], [1, 1]], "routed": ["mode": "walking"]]]]
        #expect(CanvasImport.annotation(from: feature)?.routedGeometry == [[0, 0], [1, 1]])
    }

    @Test func aCuratedSourceBecomesAStyleOrARemoteDataLayer() {
        let raster = CanvasImport.layer(for: CanvasImport.library.first { $0.id == "osm-raster" }!, name: "OSM")
        #expect(raster.kind == .style && raster.configuration?["type"] == "raster")
        let zones = CanvasImport.layer(for: CanvasImport.library[0], name: "Zones")
        #expect(zones.kind == .data && zones.url?.hasPrefix("https://") == true && zones.render == "shapes")
    }

    @Test func tableRowsFilterOnAnyCell() {
        let features: [JSONValue] = [["properties": ["name": "Blue Bottle", "rating": 4.5]], ["properties": ["name": "Amélie's"]]]
        let columns = AttributeTable.columns(features)
        #expect(columns.map(\.key) == ["name", "rating"])
        #expect(AttributeTable.rows(features, columns, query: "blue").map(\.index) == [0])
        #expect(AttributeTable.rows(features, columns).count == 2)
    }
}
