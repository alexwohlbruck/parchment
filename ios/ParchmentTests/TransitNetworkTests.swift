import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

/// Reads the web's own export, so a change to its builders shows here.
struct PortolanLayersTests {
    private static let exportFile: URL = {
        let dir = URL(filePath: #filePath).deletingLastPathComponent().appending(path: "../../web/public/styles/v1").standardized
        let names = (try? FileManager.default.contentsOfDirectory(atPath: dir.path)) ?? []
        return dir.appending(path: names.first { $0.hasPrefix("portolan-layers.") } ?? "portolan-layers.json")
    }()

    private func data() throws -> Data { try Data(contentsOf: Self.exportFile) }

    private func layers(_ variant: String) throws -> PortolanLayers {
        try #require(PortolanLayers(data: try data(), variant: variant))
    }

    @Test func fillsAFeedsRibbonsWithItsIdAndClassStyle() throws {
        let ribbons = try layers("charlotte-light-badge-hd").ribbons(feed: "_local", style: PortolanFilters.modeStyle(nil))
        #expect(ribbons.map(\.id) == ["portolan-ribbon-steady-_local", "portolan-ribbon-transition-_local",
                                      "portolan-ribbon-bridge-_local", "portolan-ribbon-ferry-_local"])
        #expect(ribbons.map(\.ramp) == [false, true, true, false])
        #expect(ribbons[0].spec["source"] == .string("portolan-tiles-_local"))
        let text = ribbons.map { PortolanLayers.json($0.spec) }.joined()
        #expect(!text.contains("{w}") && !text.contains("{feed}"))
    }

    @Test func lettersTheStationsForTheVariantsBasemap() throws {
        let light = try layers("charlotte-light-badge-hd")
        let dark = try layers("charlotte-dark-badge-hd")
        #expect(light.theme.labelColor == .string("#283043"))
        #expect(dark.theme.labelColor == .string("#e9ebf2"))
        let labels = try #require(light.symbols().first { $0["id"] == .string("portolan-station-labels") })
        #expect(labels["paint"]?["text-color"] == .string("#283043"))
        #expect(light.theme.labelsBefore != nil)
        #expect(PortolanLayers(data: try data(), variant: "nowhere") == nil)
    }

    @Test func letsTheLineBulletsBeTapped() throws {
        let layers = try layers("charlotte-light-badge-hd")
        #expect(layers.routeClickLayers == ["portolan-cats", "portolan-cat-text"])
        let ids = Set(layers.symbols().compactMap { $0["id"]?.stringValue })
        #expect(ids.isSuperset(of: layers.routeClickLayers))
    }

    @Test func buildsTheSameHourFilterAsTheWeb() throws {
        let samples = try #require(try JSONValue(data: data())["actsSamples"]?.arrayValue)
        #expect(!samples.isEmpty)
        for sample in samples {
            let day = try #require(sample["day"]?.numberValue), hour = try #require(sample["hour"]?.numberValue)
            #expect(sample["filter"] == PortolanFilters.acts(day: Int(day), hour: Int(hour)))
        }
    }

    @Test func combinesALayersOwnFilterWithTheLiveClausesOrKeepsItAlone() throws {
        let own: JSONValue = .array([.string("has"), .string("x")])
        #expect(PortolanFilters.compose(own, []) == own)
        let off = try #require(PortolanFilters.classes(off: ["bus", "aerial"]))
        let composed = try #require(PortolanFilters.compose(own, [off]))
        #expect(JSONText.string(composed) == #"["all",["has","x"],["!",["in",["get","mode"],["literal",["aerial","bus"]]]]]"#)
        #expect(PortolanFilters.classes(off: []) == nil)
    }

    @Test func holdsFerriesUnderTheirCeiling() {
        let style = PortolanFilters.modeStyle(.object(["modes": .object(["ferry": .object(["width": .number(2)]), "metro": .object(["opacity": .number(0.8)])])]))
        let mode: JSONValue = .array([.string("coalesce"), .array([.string("get"), .string("mode")]), .string("")])
        #expect(style.width == .array([.string("match"), mode, .string("ferry"), .number(0.45), .string("metro"), .number(1), .number(1)]))
        #expect(style.opacity == .array([.string("match"), mode, .string("ferry"), .number(0.4), .string("metro"), .number(0.8), .number(1)]))
    }
}

struct PortolanMountsTests {
    private typealias M = PortolanMounts
    private let midtown = M.Viewport(w: -74.0, s: 40.74, e: -73.97, n: 40.76)

    private func feed(_ id: String, _ lng: Double, _ lat: Double) -> PortolanIndexEntry {
        PortolanIndexEntry(feed: id, bounds: [lng - 0.01, lat - 0.01, lng + 0.01, lat + 0.01], maxzoom: 15)
    }

    private var nyc: PortolanIndexEntry { feed("nyc", -73.985, 40.75) }
    private var boston: PortolanIndexEntry { feed("boston", -71.06, 42.36) }

    @Test func wantsTheFeedsTheViewportTouchesAndKeepsTheOnesItLeft() {
        #expect(M.plan([nyc, boston], view: midtown, mounted: []) == M.Plan(want: [nyc], drop: []))
        #expect(M.plan([nyc, boston], view: midtown, mounted: ["nyc", "boston"]) == M.Plan(want: [nyc], drop: []))
    }

    @Test func dropsTheFarthestSparePastTheCapAndAnyTheIndexNoLongerLists() {
        let far = (0..<M.maxKept).map { feed("far\($0)", -73.985 + Double($0) + 1, 40.75) }
        #expect(M.plan([nyc] + far, view: midtown, mounted: Set(far.map(\.feed))).drop == ["far\(M.maxKept - 1)"])
        #expect(M.plan([nyc], view: midtown, mounted: ["nyc", "gone"]).drop == ["gone"])
    }

    @Test func capsTheWantedSetNearestTheMiddleFirst() {
        let many = (0..<M.maxMounted + 5).map { i in
            let lng = -73.985 + Double(i) * 0.0005
            return PortolanIndexEntry(feed: "f\(i)", bounds: [lng, 40.75, lng, 40.75], maxzoom: 15)
        }
        #expect(M.plan(many.reversed(), view: midtown, mounted: []).want.map(\.feed) == many.prefix(M.maxMounted).map(\.feed))
    }

    @Test func leavesAMergedTiersFeedsOutOfThePerFeedPyramids() {
        let tier = MergedTier(tier: "_local", feeds: ["nyc"], maxzoom: 15)
        #expect(M.perFeed([nyc, boston], merged: [tier]) == [boston])
    }

    @Test func readsAMergedManifestAndNothingFromOneWithoutFeeds() throws {
        let json = try JSONValue(text: #"{"feeds":["a",""],"maxzoom":18,"bounds":[1,2,3,4],"version":"v9"}"#)
        #expect(MergedTier(tier: "_local", json: json) == MergedTier(tier: "_local", feeds: ["a"], maxzoom: 18, bounds: [1, 2, 3, 4], version: "v9"))
        #expect(MergedTier(tier: "_local", json: try JSONValue(text: #"{"feeds":[]}"#)) == nil)
    }

    @Test func asksForBarrelmansElevationFormatAfterATiersVersion() {
        #expect(M.tiles(proxyBase: "https://s/proxy/portolan", feed: "_local", version: "v9") == "https://s/proxy/portolan/_local/{z}/{x}/{y}.mvt?v=v9&elevation=7")
        #expect(M.tiles(proxyBase: "https://s/proxy/portolan", feed: "f-dr5r x") == "https://s/proxy/portolan/f-dr5r%20x/{z}/{x}/{y}.mvt?elevation=7")
    }
}

struct StationSymbolsTests {
    private typealias S = StationSymbols
    private let awake = String(repeating: "f", count: 42)
    private let asleep = String(repeating: "0", count: 42)
    private let rows = { (name: String) in name.split(separator: " ").count }

    private func station(_ name: String, _ routes: String, _ extra: S.Props = [:]) -> S.Props {
        let base: S.Props = [
            "ftype": "station", "name": name, "routes": routes, "labels": routes,
            "route_colors": routes.split(separator: ",").map { _ in "2850AD" }.joined(separator: ","), "gtfs_ids": "f-x-nyc:\(name)",
        ]
        return base.merging(extra) { _, new in new }
    }

    @Test func givesAStationItsBulletStripAndWrapCount() {
        let p = S.prepare(station("Times Sq", "A,C"), at: nil, classesOff: [], rows: rows)
        #expect(p["brow"] as? String == "row-blt-2850AD--A|blt-2850AD--C")
        #expect(p["nrows"] as? Int == 2)
    }

    @Test func drawsAMarkerAsDotsOrAsAPillWhenItsLinesFillTheBundle() {
        #expect(S.prepare(["ftype": "marker", "dots": "FCCC0A@2"], at: nil, classesOff: [], rows: rows)["icon"] as? String == "dots-FCCC0A@2")
        #expect(S.prepare(["ftype": "marker", "span_px": 12.0], at: nil, classesOff: [], rows: rows)["icon"] as? String == "pill-12")
    }

    @Test func skipsBusesRegionalRailAndExpressVariantsInAStrip() {
        let p = station("Hub", "6,6X,M15,LIRR", ["modes": "metro,metro,bus,regional"])
        #expect(S.bulletIds(p) == ["blt-2850AD--6"])
    }

    @Test func fadesTheLinesNotRunningAtTheHourAndHidesAStationWithNone() {
        let p = station("Two", "A,C", ["acts": "\(awake);\(asleep)"])
        let at = ServiceHour(day: 0, hour: 3)
        #expect(S.prepare(p, at: at, classesOff: [], rows: rows)["brow"] as? String == "row-blt-2850AD--A|blt-2850AD--C~")
        #expect(S.visible(p, at: at, classesOff: []))
        #expect(!S.visible(station("Night", "C", ["acts": asleep]), at: at, classesOff: []))
    }

    @Test func aClassSwitchedOffTakesItsStationsAndTheirBullets() {
        let bus = station("Stop", "M15", ["modes": "bus"])
        #expect(S.shown([(1, bus)], view: S.View(at: nil, classesOff: ["bus"]), rows: rows) { _ in Self.origin }.isEmpty)
        #expect(S.shown([(1, bus)], view: S.View(at: nil, classesOff: []), rows: rows) { _ in Self.origin }.map { $0.1["name"] as? String } == ["Stop"])
    }

    @Test func opensTheWholeComplexAsItsOSMStationOrElseItsFirstTransitlandStop() {
        #expect(S.stopPath(["osm": "node/42", "gtfs_ids": "f-x:1"]) == "/place/node/42?complex=1")
        #expect(S.stopPath(["gtfs_ids": "bad;f-x-nyc:A12;f-y:2"]) == "/place/provider/transitland/f-x-nyc:A12?complex=1")
        #expect(S.stopPath(["name": "Nowhere"]) == nil)
    }

    @Test func wrapsANameOnlyWhenItClearlyOverrunsAndNeverPastItsBreakPoints() {
        #expect(S.estRows("Short") { _ in 500 } == 1)
        #expect(S.estRows("Unbreakablename") { _ in 3000 } == 1)
        #expect(S.estRows("Long Name Here") { _ in 1500 } == 2)
        #expect(S.estRows("Just Over") { _ in 1100 } == 1)
    }

    private static let origin = Coordinates(lat: 0, lng: 0)

    private func cat(_ extra: S.Props = [:]) -> S.Props {
        let base: S.Props = ["ftype": "cat", "route": "f2:6", "mode": "metro", "label": "6", "hex": "00933C", "band": 14,
                             "vec": "[0,-1.5]", "veclo": "[0,-0.75]"]
        return base.merging(extra) { _, new in new }
    }

    @Test func readsABulletsOffsetsFromTheirJSONTextOrDropsIt() throws {
        let p = try #require(S.catAnchors(cat()))
        #expect(p["vec"] as? [Double] == [0, -1.5])
        #expect(p["veclo"] as? [Double] == [0, -0.75])
        #expect(S.catAnchors(cat(["vec": "[0,"])) == nil)
        #expect(S.catAnchors(cat(["veclo": "[1]"])) == nil)
    }

    @Test func aBulletGoesWithItsLinesClassAndHourAndKeepsNoStrip() {
        let shown = S.shown([(1, cat())], view: S.View(at: nil, classesOff: []), rows: rows) { _ in Self.origin }
        #expect(shown.first?.1["routes"] as? String == "f2:6")
        #expect(shown.first?.1["brow"] == nil)
        #expect(S.shown([(1, cat())], view: S.View(at: nil, classesOff: ["metro"]), rows: rows) { _ in Self.origin }.isEmpty)
        #expect(S.shown([(1, cat(["acts": asleep]))], view: S.View(at: ServiceHour(day: 0, hour: 3), classesOff: []), rows: rows) { _ in Self.origin }.isEmpty)
    }

    @Test func drawsAnImageOnlyForBulletsThatAreNotLettered() {
        #expect(S.catImageId(cat()) == "blt-00933C--6")
        #expect(S.catImageId(cat(["text": true, "label": "Hudson"])) == nil)
        #expect(S.catImageId(station("Hub", "6")) == nil)
    }

    @Test func foldsASymbolsCopiesFromCachedZoomLevelsNotItsNeighbours() {
        let seen = SymbolDedup()
        #expect(seen.add("markers|Times Sq-42 St|S", lng: -73.98637533, lat: 40.75634358))
        #expect(!seen.add("markers|Times Sq-42 St|S", lng: -73.98636996, lat: 40.75633850))
        #expect(seen.add("markers|Times Sq-42 St|7", lng: -73.98636996, lat: 40.75633850))
        #expect(seen.add("markers|Times Sq-42 St|S", lng: -73.98710489, lat: 40.75527081))
    }
}

struct PortolanRouteRefTests {
    @Test func stripsOnlyAMergedPyramidsFeedPrefix() {
        #expect(PortolanRouteRef.bareRouteId("f3:2") == "2")
        #expect(PortolanRouteRef.bareRouteId("SEPTA:BSL") == "SEPTA:BSL")
        #expect(PortolanRouteRef.bareRouteId("f:2") == "f:2")
    }

    @Test func namesTheRouteItsClassWhereAndItsCacheKey() throws {
        let ref = try #require(PortolanRouteRef(["route": "f2:6", "mode": "metro", "_feed": "_local"], lng: -73.97, lat: 40.75))
        #expect(ref.routeId == "6")
        #expect(ref.mode == "metro")
        #expect(ref.key == "_local|f2:6")
        #expect(PortolanRouteRef(["route": "6", "mode": ""], lng: 0, lat: 0)?.mode == nil)
        #expect(PortolanRouteRef(["mode": "metro"], lng: 0, lat: 0) == nil)
        #expect(PortolanRouteRef(["route": "6"], lng: .nan, lat: 0) == nil)
    }
}
