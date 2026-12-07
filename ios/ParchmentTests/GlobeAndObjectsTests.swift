import Foundation
import Testing
@testable import Parchment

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
