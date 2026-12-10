import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct GlobeSkyTests {
    private let controls = GlobeSky.Controls(hiddenStyles: ["chart"])

    @Test func standardMapShowsSpaceUnlit() {
        let options = GlobeSky.options(basemap: .standard, mapStyle: "charlotte", dayNight: false, fixedTime: nil, controls: controls)
        #expect(options == .init(satellite: false, hidden: false, lighting: false, date: nil))
    }

    @Test func satelliteAndHybridDarkenTheNight() {
        for basemap in [Basemap.satellite, .hybrid] {
            #expect(GlobeSky.options(basemap: basemap, mapStyle: "chart", dayNight: false, fixedTime: nil, controls: controls).satellite)
        }
    }

    @Test func engravedStandardMapHidesSpaceButImageryDoesNot() {
        #expect(GlobeSky.options(basemap: .standard, mapStyle: "chart", dayNight: false, fixedTime: nil, controls: controls).hidden)
        #expect(!GlobeSky.options(basemap: .hybrid, mapStyle: "chart", dayNight: false, fixedTime: nil, controls: controls).hidden)
    }

    @Test func dayNightLightsAndFixedTimePlacesTheSun() {
        let time = Date(timeIntervalSince1970: 1_782_043_200)
        let options = GlobeSky.options(basemap: .standard, mapStyle: "charlotte", dayNight: true, fixedTime: time, controls: controls)
        #expect(options.lighting)
        #expect(options.date == time)
    }

    @Test func readsHiddenStylesAndToleratesOldExports() throws {
        let data = Data(#"{"globeSky":{"hiddenStyles":["chart"]}}"#.utf8)
        #expect(try GlobeSky.Controls.parse(controls: data) == controls)
        #expect(try GlobeSky.Controls.parse(controls: Data("{}".utf8)) == .none)
    }

    @Test func imagesFollowTheEngineOrder() {
        #expect(GlobeSky.images.first == "globe-sky-night-lights.webp")
        #expect(GlobeSky.images[2] == "globe-sky-transmittance.png")
        #expect(GlobeSky.images.count == 6)
    }

    @Test func overlayLeavesTheGlobesLowZoomsToTheSky() throws {
        let globe = DayNight.opacity(globe: true)
        #expect(globe[4] as? Int == 0)
        #expect(DayNight.opacity(globe: false)[4] as? Int == 1)
    }
}

struct MapObjectsTests {
    private let utc: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }()

    @Test func dayOfYearCountsFromJanuaryFirst() {
        #expect(MapObjects.dayOfYear(Date(timeIntervalSince1970: 1_767_225_600), calendar: utc) == 0)
        #expect(MapObjects.dayOfYear(Date(timeIntervalSince1970: 1_782_043_200), calendar: utc) == 171)
    }

    @Test func yearAtMatchesTheWeb() {
        #expect(MapObjects.yearAt(day: 100, lat: 10) == MapObjects.midsummer)
        #expect(abs(MapObjects.yearAt(day: 100, lat: 40) - 100.0 / 365) < 1e-12)
        #expect(abs(MapObjects.yearAt(day: 300, lat: -40) - (300.0 / 365 + 0.5 - 1)) < 1e-12)
    }

    @Test func seasonsOffHoldsMidsummer() {
        let options = MapObjects.options(flavor: .dark, seasons: false, date: .now, latitude: 52)
        #expect(options == .init(dark: true, followsSeasons: false, year: MapObjects.midsummer, opacity: 1))
    }

    @Test func onlyTheDrawnMapCarriesObjects() {
        #expect(MapObjects.shown(objects3d: true, basemap: .standard))
        #expect(!MapObjects.shown(objects3d: true, basemap: .hybrid))
        #expect(!MapObjects.shown(objects3d: false, basemap: .standard))
    }
}

struct LandmarksTests {
    private let floats = (0..<18).map { Double($0) / 100 }
    private var controls: Landmarks.Controls {
        let summer = floats, winter = floats.map { $0 + 0.5 }
        return .init(sourceId: "landmarks", sourceLayer: "landmarks",
                     surfaces: ["charlotte": ["light": .init(held: floats, seasonal: [summer, winter])]])
    }
    private let objects = MapObjects.Options(dark: false, followsSeasons: false, year: MapObjects.midsummer, opacity: 1)

    @Test func readsTheExportAndToleratesOldOnes() throws {
        let data = Data(#"{"landmarks":{"sourceId":"landmarks","sourceLayer":"landmarks","surfaces":{"charlotte":{"light":{"held":[1],"seasonal":[]}}}}}"#.utf8)
        #expect(try Landmarks.Controls.parse(controls: data)?.surfaces["charlotte"]?["light"]?.held == [1])
        #expect(try Landmarks.Controls.parse(controls: Data("{}".utf8)) == nil)
    }

    @Test func splitsTheEighteenFloatsInEngineOrder() throws {
        let surfaces = try #require(Landmarks.Surfaces(floats: floats))
        #expect(surfaces.foliage == [0, 0.01, 0.02])
        #expect(surfaces.pathCasing == [0.15, 0.16, 0.17])
        #expect(Landmarks.Surfaces(floats: [1, 2]) == nil)
    }

    @Test func seasonsOffHoldsAndSeasonsOnInterpolatesAndWraps() {
        #expect(Landmarks.surfaces(controls, mapStyle: "charlotte", flavor: .light, seasons: false, year: 0.7)?.foliage == [0, 0.01, 0.02])
        let quarter = Landmarks.surfaces(controls, mapStyle: "charlotte", flavor: .light, seasons: true, year: 0.25)
        #expect(zip(quarter?.foliage ?? [], [0.25, 0.26, 0.27]).allSatisfy { abs($0 - $1) < 1e-9 })
        let wrapped = Landmarks.surfaces(controls, mapStyle: "charlotte", flavor: .light, seasons: true, year: 0.75)
        #expect(abs((wrapped?.foliage[0] ?? 0) - 0.25) < 1e-9)
    }

    @Test func unknownStyleLeavesTheEngineDefaults() {
        #expect(Landmarks.surfaces(controls, mapStyle: "chart", flavor: .light, seasons: false, year: 0) == nil)
    }

    @Test func rideOnObjectsAndTheSource() {
        #expect(Landmarks.options(controls: controls, hasSource: { _ in true }, objects: nil, mapStyle: "charlotte", reducesMotion: false) == nil)
        #expect(Landmarks.options(controls: controls, hasSource: { _ in false }, objects: objects, mapStyle: "charlotte", reducesMotion: false) == nil)
        #expect(Landmarks.options(controls: nil, hasSource: { _ in true }, objects: objects, mapStyle: "charlotte", reducesMotion: false) == nil)
        let options = Landmarks.options(controls: controls, hasSource: { _ in true }, objects: objects, mapStyle: "charlotte", reducesMotion: true)
        #expect(options?.reducesMotion == true)
        #expect(options?.dark == false)
        #expect(options?.surfaces?.grass == [0.09, 0.1, 0.11])
    }

    @Test func darkThemeReadsTheDarkFlavor() {
        let dark = MapObjects.Options(dark: true, followsSeasons: false, year: 0, opacity: 1)
        let options = Landmarks.options(controls: controls, hasSource: { _ in true }, objects: dark, mapStyle: "charlotte", reducesMotion: false)
        #expect(options?.dark == true)
        #expect(options?.surfaces == nil)
    }
}
