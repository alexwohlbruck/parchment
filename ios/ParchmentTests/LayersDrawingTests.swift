import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private let cycling = "default:group:cycling"
private let transit = "default:group:transit"
private let daynight = "default:group:daynight"

private let appearancesTable: LayerAppearanceTable = [
    cycling: [
        LayerAppearance(id: "infrastructure", name: "layers.appearances.cycling.infrastructure",
                        groupIds: ["\(cycling):cycleways", "\(cycling):bicycle-paths"], swatch: []),
        LayerAppearance(id: "suitability", name: "layers.appearances.cycling.comfort",
                        groupIds: ["default:group:bike-suitability"], swatch: [],
                        legend: .init(from: "layers.appearances.cycling.stressful", to: "layers.appearances.cycling.comfortable", colors: ["#f00", "#0f0"])),
    ],
    transit: [
        LayerAppearance(id: "live", name: "layers.appearances.transit.live", swatch: []),
        LayerAppearance(id: "full-service", name: "layers.appearances.transit.fullService", swatch: []),
    ],
]

struct LayerAppearancesTests {
    @Test func fallsBackToTheFirstAppearance() {
        #expect(LayerAppearances.resolve(cycling, stored: nil, in: appearancesTable)?.id == "infrastructure")
        #expect(LayerAppearances.resolve(cycling, stored: "gone", in: appearancesTable)?.id == "infrastructure")
        #expect(LayerAppearances.resolve(cycling, stored: "suitability", in: appearancesTable)?.id == "suitability")
        #expect(LayerAppearances.resolve("default:group:terrain", stored: nil, in: appearancesTable) == nil)
    }

    @Test func showsOnlyTheChosenAppearanceAndNothingWhileOff() {
        let suitability = LayerAppearances.resolve(cycling, stored: "suitability", in: appearancesTable)!
        let on = LayerAppearances.groupVisibility(cycling, layerVisible: true, appearance: suitability, in: appearancesTable)
        #expect(on["default:group:bike-suitability"] == true)
        #expect(on["\(cycling):cycleways"] == false)
        let off = LayerAppearances.groupVisibility(cycling, layerVisible: false, appearance: suitability, in: appearancesTable)
        #expect(off.values.allSatisfy { !$0 })
    }

    @Test func readsTheExportedAppearances() throws {
        let json = #"""
        {"layerAppearances": {"paths": [{"d": "M0 0 L1 1", "width": 4}],
          "groups": {"default:group:cycling": [{"id": "infrastructure", "name": "n", "groupIds": ["a"], "swatch": [{"color": "#1d8663", "dash": "5 3"}]}]}},
         "temporalLayers": [{"groupId": "default:group:transit", "appearances": ["live"]}, {"groupId": "default:group:daynight"}]}
        """#
        let controls = try LayerAppearanceControls.parse(controls: Data(json.utf8))
        #expect(controls.paths == [.init(d: "M0 0 L1 1", width: 4)])
        #expect(controls.table[cycling]?.first?.swatch.first?.dash == "5 3")
        #expect(controls.temporalLayers.map(\.groupId) == [transit, daynight])
    }
}

struct MapTimeTests {
    private let calendar = Calendar(identifier: .gregorian)

    /// 2026-08-17 is a Monday.
    private func date(_ day: Int, _ hour: Int = 0, _ minute: Int = 0, _ second: Int = 0) -> Date {
        calendar.date(from: DateComponents(year: 2026, month: 8, day: day, hour: hour, minute: minute, second: second))!
    }

    @Test func weekdayIndexIsMondayFirst() {
        #expect(MapTime.weekdayIndex(date(17), calendar: calendar) == 0)
        #expect(MapTime.weekdayIndex(date(23), calendar: calendar) == 6)
    }

    @Test func sameDaySlotKeepsTheDate() {
        let slot = MapTime.dateAtDaySlot(0, minutes: 14 * 60 + 5, from: date(17, 9, 41, 30), calendar: calendar)
        let parts = calendar.dateComponents([.day, .hour, .minute, .second], from: slot)
        #expect([parts.day, parts.hour, parts.minute, parts.second] == [17, 14, 5, 0])
    }

    @Test func anEarlierWeekdayRollsIntoNextWeek() {
        let thursday = date(20, 12)
        let slot = MapTime.dateAtDaySlot(1, minutes: 30, from: thursday, calendar: calendar)
        #expect(MapTime.weekdayIndex(slot, calendar: calendar) == 1)
        #expect(slot > thursday)
        #expect(calendar.component(.day, from: slot) == 25)
    }

    @Test func roundTripsThroughMinutesAndWeekday() {
        for day in 0..<7 {
            let slot = MapTime.dateAtDaySlot(day, minutes: 23 * 60 + 55, from: date(17, 9, 41), calendar: calendar)
            #expect(MapTime.weekdayIndex(slot, calendar: calendar) == day)
            #expect(MapTime.minutesOfDay(slot, calendar: calendar) == 23 * 60 + 55)
        }
    }

    @Test func theLiveClockMovesOnTheHourUnlessFollowedByTheMinute() {
        let store = MapTimeStore(temporalLayers: [])
        let local = Calendar.current
        let at = { (hour: Int, minute: Int) in local.date(from: DateComponents(year: 2026, month: 8, day: 18, hour: hour, minute: minute))! }
        store.advance(byMinute: true, at: at(9, 10))
        store.advance(byMinute: false, at: at(9, 40))
        #expect(store.now == at(9, 10))
        #expect(store.serviceHour == ServiceHour(day: 1, hour: 9))
        store.advance(byMinute: false, at: at(10, 1))
        #expect(store.now == at(10, 1))
        #expect(store.serviceHour == ServiceHour(day: 1, hour: 10))
        store.advance(byMinute: true, at: at(10, 2))
        #expect(store.now == at(10, 2))
    }

    @Test func aFixedTimeIsNotAdvanced() {
        let store = MapTimeStore(temporalLayers: [])
        store.setFixedTime(day: 2, minutes: 3 * 60 + 30)
        store.advance(byMinute: true)
        #expect(store.serviceHour == ServiceHour(day: 2, hour: 3))
    }

    private let temporal = [TemporalLayer(groupId: transit, appearances: ["live"]), TemporalLayer(groupId: daynight)]

    private func active(_ visible: [String], _ appearances: [String: String] = [:]) -> [String] {
        TemporalLayers.activeIds(temporal, isVisible: visible.contains, appearanceOf: { appearances[$0] })
    }

    @Test func activeTemporalLayers() {
        #expect(active([]) == [])
        #expect(active([daynight]) == [daynight])
        #expect(active([transit], [transit: "live"]) == [transit])
        #expect(active([transit], [transit: "full-service"]) == [])
        #expect(active([daynight, transit], [transit: "live"]) == [transit, daynight])
    }
}

struct TransitClassGroupTests {
    @Test func otherTakesWhatTheRestLeave() {
        #expect(TransitClassGroup.other.members == ["aerial"])
    }

    @Test func classVisibilityCoversEveryClass() {
        let visibility = TransitClassGroup.classVisibility([.rail: false, .bus: true, .ferry: true, .other: false])
        #expect(Set(visibility.keys) == Set(TransitClassGroup.portolanClasses))
        #expect(visibility["metro"] == false)
        #expect(visibility["cable"] == false)
        #expect(visibility["bus"] == true)
        #expect(visibility["aerial"] == false)
    }
}

struct ImageryStackTests {
    private func imagery(_ id: String, type: String = "raster") -> Layer {
        Layer(id: id, name: id, type: "imagery", showInLayerSelector: false, visible: true, order: 0, isSubLayer: true,
              configuration: .object(["id": .string(id), "source": .object(["id": .string(id), "type": .string(type), "tileSize": .number(256)])]))
    }

    @Test func resolvesTheChosenRastersTopFirst() {
        let layers = [imagery("default:imagery-esri"), imagery("default:imagery-usgs-naip"), imagery("default:imagery-google", type: "3d-tiles")]
        let stack = ImageryStack.resolve(
            ["default:imagery-google", "default:imagery-usgs-naip", "default:imagery-gone", "default:imagery-esri"],
            layers: ImageryStack.available(layers)
        )
        #expect(stack.map(\.id) == ["default:imagery-usgs-naip", "default:imagery-esri"])
        #expect(stack[0].source["id"] == nil)
    }

    @Test func offersPhotorealisticOnlyWithThePermissionOnceTheEngineDrawsIt() {
        let layers = [imagery("default:imagery-esri"), imagery("default:imagery-google", type: "3d-tiles")]
        #expect(ImageryStack.canPickPhotorealistic(premium: true))
        #expect(!ImageryStack.canPickPhotorealistic(premium: true, engineDrawsMesh: false))
        #expect(!ImageryStack.canPickPhotorealistic(premium: false, engineDrawsMesh: true))
        #expect(ImageryStack.canPickPhotorealistic(premium: true, engineDrawsMesh: true))
        #expect(ImageryStack.available(layers).map(\.id) == ["default:imagery-esri"])
        #expect(ImageryStack.available(layers, photorealistic: true).map(\.id) == ["default:imagery-esri", "default:imagery-google"])
    }

    @Test func keepsThe3DTilesAsTheirOwnKind() {
        let layers = ImageryStack.available([imagery("a"), imagery("mesh", type: "3d-tiles")], photorealistic: true)
        let stack = ImageryStack.resolve(["mesh", "a"], layers: layers)
        #expect(stack.map(\.kind) == [.tiles3d, .raster])
        #expect(ImageryStack.photorealisticSource(stack)?.id == "mesh")
        #expect(ImageryStack.photorealisticSource(Array(stack.dropFirst())) == nil)
    }

    @Test func drawsTheMeshOverTheRastersFromZ12() {
        let layers = ImageryStack.available([imagery("a"), imagery("b"), imagery("mesh", type: "3d-tiles")], photorealistic: true)
        let under3d = ImageryStack.style(ImageryStack.resolve(["mesh", "a", "b"], layers: layers))
        #expect(under3d.layers.map { $0["id"] as! String } == ["imagery:b", "imagery:a", "imagery:mesh"])
        #expect(under3d.layers.prefix(2).allSatisfy { $0["maxzoom"] == nil })
        let mesh = under3d.layers[2]
        #expect(mesh["type"] as? String == "mesh-3d")
        #expect(mesh["source"] as? String == "imagery:mesh")
        #expect(mesh["minzoom"] as? Double == 12)
        #expect((under3d.sources["imagery:mesh"] as? [String: Any])?["type"] as? String == "3d-tiles")
    }

    @Test func reordersTheShownSourcesKeepingHiddenOnesInTheirSlots() {
        #expect(ImageryStack.reorder(["naip", "google", "esri"], shownOrder: ["esri", "naip"]) == ["esri", "google", "naip"])
    }

    @Test func drawsTheBottomSourceFirstUnderEverything() {
        let stack = ImageryStack.resolve(ImageryStack.defaultStack, layers: [imagery("default:imagery-esri"), imagery("default:imagery-usgs-naip")])
        var style: [String: Any] = ["sources": ["base": [:]], "layers": [["id": "Background"]]]
        ImageryStack.insert(stack, into: &style)
        let ids = (style["layers"] as! [[String: Any]]).map { $0["id"] as! String }
        #expect(ids == ["imagery:default:imagery-esri", "imagery:default:imagery-usgs-naip", "Background"])
        #expect((style["sources"] as! [String: Any]).count == 3)
    }

    @Test func keepsTheBackgroundUnderTheImagery() {
        let stack = ImageryStack.resolve(["default:imagery-esri"], layers: [imagery("default:imagery-esri")])
        var style: [String: Any] = ["sources": [:], "layers": [["id": "Background", "type": "background"], ["id": "Labels"]]]
        ImageryStack.insert(stack, into: &style)
        let ids = (style["layers"] as! [[String: Any]]).map { $0["id"] as! String }
        #expect(ids == ["Background", "imagery:default:imagery-esri", "Labels"])
    }

    @Test func anEmptyStackDrawsStandardWithoutChangingTheChoice() {
        #expect(ImageryStack.drawnBasemap(.hybrid, stack: [], hasStyle: true) == .standard)
        #expect(ImageryStack.drawnBasemap(.satellite, stack: [ImagerySource(id: "a", source: [:])], hasStyle: false) == .standard)
        #expect(ImageryStack.drawnBasemap(.satellite, stack: [ImagerySource(id: "a", source: [:])], hasStyle: true) == .satellite)
    }

    @Test func variantKeysFollowTheExport() {
        var variant = StyleVariant(mapStyle: "charlotte", flavor: .light, poiStyle: .badge, hdRoads: true)
        #expect(variant.key == "charlotte-light-badge-hd")
        variant.basemap = .hybrid
        #expect(variant.key == "charlotte-hybrid-badge-hd")
        #expect(variant.spriteKey == "charlotte-dark")
        variant.basemap = .satellite
        #expect(variant.key == "charlotte-aerial")
        #expect(variant.spriteKey == "charlotte-light")
    }
}

struct OverlayLayersTests {
    private let server = URL(string: "https://api.parchment.app")!

    @Test func fillsTheServerPlaceholders() {
        let now = ISO8601DateFormatter().date(from: "2026-12-06T01:00:00Z")!
        let resolved = OverlayPlaceholders.resolve(
            .object(["tiles": .array([.string("{PROXY_URL}/barrelman/{z}/{x}/{y}"), .string("{SERVER_URL}/x?d={YESTERDAY}")]), "n": .number(1)]),
            server: URL(string: "https://api.parchment.app/")!,
            now: now
        )
        #expect(resolved == .object([
            "tiles": .array([.string("https://api.parchment.app/proxy/barrelman/{z}/{x}/{y}"), .string("https://api.parchment.app/x?d=2026-12-05")]),
            "n": .number(1),
        ]))
    }

    private func overlay(_ id: String, slot: String?, source: String) -> OverlayLayer {
        var configuration: [String: JSONValue] = [
            "id": .string(id), "type": .string("line"),
            "source": .object(["id": .string(source), "type": .string("vector"), "tiles": .array([.string("t")])]),
            "layout": .object(["line-cap": .string("round")]),
        ]
        if let slot { configuration["slot"] = .string(slot) }
        return OverlayLayer(id: id, configuration: configuration, visible: id != "hidden")
    }

    @Test func anchorsEachOverlayAtItsSlot() {
        var style: [String: Any] = [
            "metadata": ["parchment:slots": ["grade": "Bridge", "top": NSNull()]],
            "sources": [:],
            "layers": [["id": "Road"], ["id": "Bridge"], ["id": "Labels"]],
        ]
        OverlayLayers.insert([
            overlay("cycleways", slot: "grade", source: "cycling"),
            overlay("hidden", slot: "grade", source: "cycling"),
            overlay("labels", slot: "top", source: "cycling"),
            overlay("loose", slot: nil, source: "other"),
        ], into: &style)
        let layers = style["layers"] as! [[String: Any]]
        #expect(layers.map { $0["id"] as! String } == ["Road", "cycleways", "hidden", "Bridge", "Labels", "labels", "loose"])
        let cycleways = layers[1]
        #expect(cycleways["source"] as? String == "cycling")
        #expect(cycleways["slot"] == nil)
        #expect((cycleways["layout"] as! [String: Any])["visibility"] as? String == "visible")
        #expect((layers[2]["layout"] as! [String: Any])["visibility"] as? String == "none")
        #expect(Set((style["sources"] as! [String: Any]).keys) == ["cycling", "other"])
    }

    @Test func drawsOnlyLayersUnderDrawableGroups() {
        func layer(_ id: String, group: String?, type: String = "custom", configId: String? = nil) -> Layer {
            Layer(id: id, name: id, type: type, showInLayerSelector: true, visible: true, order: 0, groupId: group, isSubLayer: false,
                  configuration: .object(["id": .string(configId ?? id)]))
        }
        func group(_ id: String, parent: String? = nil) -> LayerGroup {
            LayerGroup(id: id, name: id, showInLayerSelector: true, visible: true, order: 0, parentGroupId: parent)
        }
        let library = LayerLibrary(
            layers: [
                layer("bike", group: "\(cycling):cycleways"),
                layer("station", group: transit),
                layer("terminator", group: daynight, configId: DayNight.layerId),
                layer("friends", group: nil, type: "friends"),
            ],
            groups: [group(cycling), group("\(cycling):cycleways", parent: cycling), group(transit), group(daynight)]
        )
        #expect(OverlayLayers.drawn(library).map(\.id) == ["bike"])
    }
}

struct DayNightTests {
    @Test func placesTheOverheadSunAtTheSeasonalLatitude() {
        for (date, latitude) in [("2026-03-20T12:00:00Z", 0.0), ("2026-06-21T12:00:00Z", 23.44), ("2026-12-21T12:00:00Z", -23.44)] {
            let point = SunPosition.subSolarPoint(ISO8601DateFormatter().date(from: date)!)
            #expect(abs(point.lat - latitude) < 0.5)
            #expect(abs(point.lng) < 3)
        }
    }

    @Test func sunIsDueSouthAtGreenwichNoonInJune() {
        let sun = SunPosition.position(ISO8601DateFormatter().date(from: "2026-06-21T12:02:00Z")!, lat: 51.48, lng: 0)
        #expect(abs(sun.azimuth * 180 / .pi - 180) < 1.5)
        #expect(abs(sun.altitude * 180 / .pi - 61.96) < 0.5)
    }

    @Test func colourBands() {
        #expect(DayNight.color(angularDistance: 80).a == 0)
        #expect(DayNight.color(angularDistance: 88.5).r == 255)
        #expect(abs(DayNight.color(angularDistance: 93).a - 0.18) < 1e-9)
        #expect(DayNight.color(angularDistance: 120) == (5, 5, 20, 0.45))
    }

    /// The web's `daynight-canvas.test.ts`: twilight lands on Mercator latitudes, the Arctic Circle included.
    @Test func mapsTwilightToMercatorRows() {
        let pixels = DayNight.render(width: 360, height: 360, date: ISO8601DateFormatter().date(from: "2026-06-21T00:00:00Z")!)
        func alpha(_ x: Int, _ y: Int) -> UInt8 { pixels[(y * 360 + x) * 4 + 3] }
        #expect(alpha(180, 90) < 25)
        #expect(alpha(180, 180) > 100)
        #expect(alpha(0, 180) == 0)
    }
}
