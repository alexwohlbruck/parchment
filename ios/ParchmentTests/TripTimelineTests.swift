import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's start-motion, trip-type, trip-groups, trip-chips, trip-signature and travel-mode tests.
struct TripShapeTests {
    @Test func headingPrefersTheCourseWhileMovingThenACalibratedCompass() {
        #expect(StartMotion.travellerHeading(HeadingSources(course: 80, speed: 5, compass: 200)) == 80)
        #expect(StartMotion.travellerHeading(HeadingSources(course: 80, speed: 0.3, compass: 200)) == 200)
        #expect(StartMotion.travellerHeading(HeadingSources(course: nil, speed: nil, compass: 200)) == 200)
        #expect(StartMotion.travellerHeading(HeadingSources(course: nil, speed: 0, compass: 200, compassAccuracy: -1)) == nil)
        #expect(StartMotion.travellerHeading(HeadingSources(course: nil, speed: 0, compass: 200, compassAccuracy: 45)) == nil)
        #expect(StartMotion.travellerHeading(HeadingSources(course: nil, speed: 0, compass: 200, compassAccuracy: 10)) == 200)
        #expect(StartMotion.travellerHeading(HeadingSources(course: nil, speed: 3, compass: nil)) == nil)
        #expect(StartMotion.travellerHeading(HeadingSources(course: .nan, speed: 3, compass: nil)) == nil)
    }

    @Test func startMotionRoundsTheHeadingAndSendsNothingItDoesNotKnow() {
        #expect(StartMotion(HeadingSources(course: 359.7, speed: 8.2, compass: nil)) == StartMotion(heading: 0, speed: 8.2))
        #expect(StartMotion(HeadingSources(course: nil, speed: nil, compass: nil)) == StartMotion())
    }

    @Test func labelsATripByItsCombinationNotItsLongestMode() {
        #expect(TripType.of([.init(mode: "walking", duration: 600), .init(mode: "transit", duration: 400), .init(mode: "walking", duration: 500)]).key
            == "transitWalking")
        #expect(TripType.of([.init(mode: "walking", duration: 120), .init(mode: "transit", duration: 1500), .init(mode: "walking", duration: 100)]).key
            == "transit")
        // 960 s of walk segments, but 300 s of it is waiting: under the threshold.
        #expect(TripType.of([.init(mode: "walking", duration: 960, waitSeconds: 300), .init(mode: "transit", duration: 1500)]).key == "transit")
        #expect(TripType.of([.init(mode: "driving", duration: 600), .init(mode: "transit", duration: 900)]).key == "parkAndRide")
    }

    @Test func tellsSharedRidesFromOwnedOnes() {
        #expect(TripType.of([.init(mode: "cycling", duration: 900, sharedVehicleType: "bike")]).key == "bikeshare")
        #expect(TripType.of([.init(mode: "cycling", duration: 900, sharedVehicleType: "scooter")]).key == "scootershare")
        #expect(TripType.of([.init(mode: "cycling", duration: 900)]).key == "cycling")
        #expect(TripType.of([.init(mode: "transit", duration: 900), .init(mode: "cycling", duration: 300, sharedVehicleType: "bike")])
            == TripType(key: "transitBikeShare", iconMode: "transit"))
    }

    @Test func theTripsIconIsItsLongestRide() {
        let segments: [TripTypeSegment] = [.init(mode: "walking", duration: 9999), .init(mode: "transit", duration: 300), .init(mode: "transit", duration: 800)]
        #expect(TripType.longestTransitSegment(segments)?.duration == 800)
        #expect(TripType.longestTransitSegment([.init(mode: "walking", duration: 300)]) == nil)
        #expect(TravelModeIcons.tripTypeIcon([.init(mode: "walking", duration: 60), .init(mode: "transit", duration: 600, routeType: "subway")])
            == "TrainFrontTunnel")
        #expect(TravelModeIcons.tripTypeIcon([.init(mode: "cycling", duration: 600)]) == "Bike")
        #expect(TravelModeIcons.segmentIcon(mode: "transit", routeType: "gondola") == "TrainFront")
        #expect(TravelModeIcons.segmentIcon(mode: "bikeshare") == "SquareParking")
    }

    private struct Trip {
        var id: String
        var rank: Int
        var segments: [TripTypeSegment]
    }

    @Test func groupsCommonTypesFirstAndKeepsRankOrderInsideEach() {
        let walk = TripTypeSegment(mode: "walking", duration: 120)
        let bike = TripTypeSegment(mode: "cycling", duration: 600)
        let train = TripTypeSegment(mode: "transit", duration: 900)
        let groups = TripType.groups([
            Trip(id: "walkTransit", rank: 3, segments: [walk, train, walk]),
            Trip(id: "bikeTransit", rank: 1, segments: [bike, train, walk]),
            Trip(id: "cycling", rank: 4, segments: [bike]),
            Trip(id: "bikeTransitLater", rank: 2, segments: [bike, train, bike]),
            Trip(id: "walkTransitLater", rank: 5, segments: [walk, train, walk]),
        ], rank: \.rank, segments: \.segments)
        #expect(groups.map(\.key) == ["transit", "cycling", "transitBike"])
        #expect(groups.map { $0.trips.map(\.id) } == [["walkTransit", "walkTransitLater"], ["cycling"], ["bikeTransit", "bikeTransitLater"]])
        #expect(TripType.groups([Trip](), rank: \.rank, segments: \.segments).isEmpty)
    }

    @Test func rendersOneChipPerLegMergingWalksAndDroppingDoorways() {
        #expect(TripChips.chips([
            ChipSegment(mode: "walking", duration: 300),
            ChipSegment(mode: "transit", routeType: "bus", lineName: "B45", lineColor: "0039A6"),
            ChipSegment(mode: "walking", duration: 120),
        ]) == [.walk(minutes: 5), .transit(label: "B45", routeType: "bus", color: "0039A6", textColor: nil), .walk(minutes: 2)])
        #expect(TripChips.chips([ChipSegment(mode: "walking", duration: 420, waitSeconds: 165)]) == [.walk(minutes: 4)])
        #expect(TripChips.chips([ChipSegment(mode: "walking", duration: 20), ChipSegment(mode: "transit", routeType: "subway", lineName: "Q")])
            == [.transit(label: "Q", routeType: "subway", color: nil, textColor: nil)])
        #expect(TripChips.chips([ChipSegment(mode: "walking", duration: 300), ChipSegment(mode: "walking", duration: 180)]) == [.walk(minutes: 8)])
        #expect(TripChips.chips([ChipSegment(mode: "transit", routeType: "ferry")]) == [.transit(label: nil, routeType: "ferry", color: nil, textColor: nil)])
        #expect(TripChips.chips([ChipSegment(mode: "cycling", duration: 900), ChipSegment(mode: "driving", duration: 600)])
            == [.vehicle(mode: "cycling", minutes: 15), .vehicle(mode: "driving", minutes: 10)])
    }

    @Test func signsATripByItsOrderedRidesSkippingWalks() {
        #expect(TripSignature.of([.init(mode: "walking"), .init(mode: "transit", lineName: "B44-SBS"), .init(mode: "walking"),
                                  .init(mode: "transit", lineName: "B38"), .init(mode: "walking")]) == "b44-sbs>b38")
        #expect(TripSignature.of([.init(mode: "walking"), .init(mode: "cycling", ownership: "shared", sharedVehicleType: "bike"),
                                  .init(mode: "walking")]) == "share-bike")
        #expect(TripSignature.of([.init(mode: "cycling"), .init(mode: "walking")]) == "bike")
        #expect(TripSignature.of([.init(mode: "walking")]) == "walk")
        #expect(TripSignature.of([.init(mode: "driving"), .init(mode: "walking"), .init(mode: "transit", lineName: "4")]) == "drive>4")
        #expect(TripSignature.of([.init(mode: "transit", lineName: "G"), .init(mode: "cycling", ownership: "shared", sharedVehicleType: "bike")])
            == "g>share-bike")
        #expect(TripSignature.of([]) == "")
    }

    @Test func modesAndLinesTakeTheirColours() {
        #expect(TravelMode.canonical("biking") == "cycling")
        #expect(TravelModeColors.color("walking") == "#00a9ff")
        #expect(TravelModeColors.caseColor("walking") == "#0069c2")
        #expect(TravelModeColors.color("hovercraft") == TravelModeColors.color("transit"))
        #expect(TravelModeColors.segmentColor(mode: "transit", lineColor: "0039A6") == "#0039A6")
        #expect(TravelModeColors.segmentColor(mode: "walking", lineColor: "") == "#00a9ff")
        #expect(TravelModeColors.segmentCaseColor(mode: "transit", lineColor: nil) == TravelModeColors.caseColor("transit"))
        #expect(TravelModeColors.segmentCaseColor(mode: "transit", lineColor: "#808080") == TravelMode.adjustLightness("#808080", -12))
    }
}

/// The web's trip-bar-scale, trip-time-axis, trip-bounds, timezone-warning and time-format tests, and the timeline's scale.
struct TripTimelineTests {
    private let t0 = ISODate.parse("2026-11-12T02:00:00Z")!

    private func at(_ minutes: Double) -> Date { t0.addingTimeInterval(minutes * 60) }

    private func leg(_ mode: String, _ from: Double, _ minutes: Double, _ lineName: String? = nil) -> BarScaleSegment {
        BarScaleSegment(mode: mode, startTime: at(from), duration: minutes * 60, lineName: lineName)
    }

    @Test func theBarStaysTimeProportionalWhenEveryRideHasRoom() {
        let x = TripBarScale.scale([leg("walking", 0, 10), leg("transit", 10, 50, "A")], start: at(0), end: at(60), width: 600)
        #expect(abs(x(at(10)) - 100) < 0.01)
        #expect(abs(x(at(60)) - 600) < 0.01)
    }

    @Test func widensAShortRideToItsBadgeAndShrinksTheRest() {
        let segments = [leg("transit", 0, 58, "Q"), leg("walking", 58, 1), leg("transit", 59, 1, "M101")]
        let x = TripBarScale.scale(segments, start: at(0), end: at(60), width: 300)
        #expect(abs((x(at(60)) - x(at(59))) - (TripBarScale.badgeWidth(segments[2]) + 6)) < 0.01)
        #expect(abs(x(at(60)) - 300) < 0.01)
        #expect(x(at(58)) < 290)
    }

    @Test func insetKeepsTheEndsClear() {
        let x = TripBarScale.scale([leg("walking", 0, 10)], start: at(0), end: at(10), width: 120, inset: 10)
        #expect(x(at(0)) == 10)
        #expect(abs(x(at(10)) - 110) < 0.01)
    }

    @Test func aWordBulletNeedsMoreRoomThanALetter() {
        #expect(TripBarScale.badgeWidth(leg("transit", 0, 1, "M101")) > TripBarScale.badgeWidth(leg("transit", 0, 1, "Q")))
        #expect(TripBarScale.badgeWidth(leg("cycling", 0, 1)) == 22)
    }

    @Test func ticksInSecondsForShortViewsAndMinutesForLongOnes() {
        #expect(TripTimeAxis.intervals(forMinutes: 2) == .seconds(tick: 10, label: 30))
        #expect(TripTimeAxis.intervals(forMinutes: 8) == .seconds(tick: 30, label: 60))
        #expect(TripTimeAxis.intervals(forMinutes: 15) == .minutes(tick: 1, label: 2))
        #expect(TripTimeAxis.intervals(forMinutes: 60) == .minutes(tick: 5, label: 10))
        #expect(TripTimeAxis.intervals(forMinutes: 181) == .minutes(tick: 15, label: 60))
    }

    @Test func leavesOffALabelThatWouldRunIntoTheOneBefore() {
        let ticks = [0.0, 20, 40, 60, 80].map { TimeTick(time: "6:\(Int($0)) AM", position: $0, isLabel: true) }
            + [TimeTick(time: "x", position: 10, isLabel: false)]
        let shown = TripTimeAxis.fittingLabels(ticks) { _ in 30 }
        #expect(shown.map(\.position) == [0, 40, 80])
    }

    private let newYork = TimeZone(identifier: "America/New_York")!
    private let usEnglish = Locale(identifier: "en_US")

    private func newYorkTime(_ hour: Int, _ minute: Int, _ second: Int) -> Date {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = newYork
        return calendar.date(from: DateComponents(year: 2026, month: 6, day: 12, hour: hour, minute: minute, second: second))!
    }

    /// Recent ICU writes a narrow no-break space before AM/PM.
    private func plain(_ text: String) -> String {
        text.replacingOccurrences(of: "\u{202F}", with: " ")
    }

    @Test func minuteTicksLandOnRoundTimesAtTheirOffset() {
        let ticks = TripTimeAxis.ticks(start: newYorkTime(10, 3, 20), visibleMinutes: 20, pxPerMinute: 6,
                                       intervals: .minutes(tick: 5, label: 10), timeZone: newYork, locale: usEnglish)
        #expect(ticks.map { Int($0.position.rounded()) } == [10, 40, 70, 100])
        #expect(ticks.map(\.isLabel) == [false, true, false, true])
        #expect(plain(ticks[1].time) == "10:10 AM")
    }

    @Test func secondTicksStartAtTheFirstRoundSecondAfterTheStart() {
        let ticks = TripTimeAxis.ticks(start: newYorkTime(10, 3, 20), visibleMinutes: 1, pxPerMinute: 60,
                                       intervals: .seconds(tick: 15, label: 60), timeZone: newYork, locale: usEnglish)
        #expect(ticks.map { Int($0.position.rounded()) } == [10, 25, 40, 55])
        #expect(ticks.map(\.isLabel) == [false, false, true, false])
        #expect(plain(ticks[0].time) == "10:03:30 AM")
    }

    @Test func aTickExactlyAtTheEndOfTheViewIsIncluded() {
        let ticks = TripTimeAxis.ticks(start: newYorkTime(10, 0, 0), visibleMinutes: 10, pxPerMinute: 1,
                                       intervals: .minutes(tick: 5, label: 10), timeZone: newYork, locale: usEnglish)
        #expect(ticks.map(\.position) == [0, 5, 10])
    }

    @Test func anOutlierDoesNotSquashTheOtherTrips() {
        let wide = TripTimeAxis.scale(segmentTimes: [at(0), at(100)], tripMinutes: [100, 20, 18], earliest: at(0), latest: at(100), barWidth: 300)
        #expect(abs(wide.fitMinutes - 26) < 1e-9)
        #expect(abs(wide.pxPerMinute - 300 / (26 + 2.6)) < 1e-9)
        #expect(wide.contentWidth > 300)
        let even = TripTimeAxis.scale(segmentTimes: [at(0), at(30)], tripMinutes: [30, 20], earliest: at(0), latest: at(30), barWidth: 300)
        #expect(abs(even.fitMinutes - 30) < 1e-9)
        #expect(abs(even.pxPerMinute - 300.0 / 33) < 1e-9)
        #expect(abs(even.x(at(10)) - 10 * even.pxPerMinute) < 1e-9)
    }

    @Test func theTimelineKeepsItsScaleBetweenOneAndAHalfAndFiftyPointsAMinute() {
        #expect(TripTimeAxis.scale(segmentTimes: [at(0), at(1)], tripMinutes: [1], earliest: at(0), latest: at(1), barWidth: 1000).pxPerMinute == 50)
        #expect(TripTimeAxis.scale(segmentTimes: [at(0), at(1000)], tripMinutes: [1000], earliest: at(0), latest: at(1000), barWidth: 300).pxPerMinute == 1.5)
    }

    private let lines = [[Coordinates(lat: 35.2, lng: -80.8), Coordinates(lat: 35.3, lng: -80.7)]]

    @Test func boundsCoverTheDrawnTripAndTheStops() {
        #expect(TripBounds.bounds(lines: lines, stops: [Coordinates(lat: 35.19, lng: -80.85)])
            == PlaceGeometry.Bounds(minLat: 35.19, minLng: -80.85, maxLat: 35.3, maxLng: -80.7))
        #expect(TripBounds.bounds(lines: [], stops: [Coordinates(lat: 35.19, lng: -80.85)]) == nil)
    }

    @Test func aTripThatAlreadyFillsTheViewStaysPut() {
        let view = MapBounds(north: 41, south: 40, east: -73, west: -74)
        #expect(TripBounds.fillsView(PlaceGeometry.Bounds(minLat: 40.2, minLng: -73.9, maxLat: 40.9, maxLng: -73.5), view: view))
        #expect(!TripBounds.fillsView(PlaceGeometry.Bounds(minLat: 40.2, minLng: -73.9, maxLat: 41.2, maxLng: -73.5), view: view))
        #expect(!TripBounds.fillsView(PlaceGeometry.Bounds(minLat: 40.5, minLng: -73.6, maxLat: 40.6, maxLng: -73.5), view: view))
        #expect(!TripBounds.fillsView(PlaceGeometry.Bounds(minLat: 40.2, minLng: -73.9, maxLat: 40.9, maxLng: -73.5), view: nil))
    }

    @Test func warnsWhenTheDestinationKeepsAnotherClock() {
        let now = ISODate.parse("2026-01-15T12:00:00Z")!
        #expect(TimezoneWarning.between(origin: "America/New_York", destination: "America/New_York", now: now) == nil)
        #expect(TimezoneWarning.between(origin: "America/New_York", destination: "America/Toronto", now: now) == nil)
        #expect(TimezoneWarning.between(origin: "America/New_York", destination: "America/Los_Angeles", now: now)
            == TimezoneWarning(offsetDifferenceMinutes: -180, offsetDifferenceText: "-3 hours"))
        #expect(TimezoneWarning.between(origin: "America/New_York", destination: "America/Halifax", now: now)
            == TimezoneWarning(offsetDifferenceMinutes: 60, offsetDifferenceText: "+1 hour"))
        #expect(TimezoneWarning.between(origin: "America/New_York", destination: "Asia/Kolkata", now: now)?.offsetDifferenceText == "+10:30 hours")
        #expect(TimezoneWarning.between(origin: "America/New_York", destination: "Mars/Olympus", now: now) == nil)
    }

    @Test func durationsReadAsMinutesThenHoursAndMinutes() {
        #expect(DurationFormat.parts(1500, units: .english) == [DurationPart(value: 25, unit: "min")])
        #expect(DurationFormat.parts(3900, units: .english) == [DurationPart(value: 1, unit: "h"), DurationPart(value: 5, unit: "m")])
        #expect(DurationFormat.parts(7200, units: .english) == [DurationPart(value: 2, unit: "h")])
        #expect(DurationFormat.long(2700, units: .english) == "45 min")
        #expect(DurationFormat.long(3900, units: .english) == "1 hr 5 min")
        #expect(DurationFormat.long(7200, units: .english) == "2 hr")
    }

    @Test func aTimeRangeDropsTheFirstMarkerOnlyWhenBothEndsShareIt() {
        let utc = TimeZone(identifier: "UTC")!
        func range(_ a: String, _ b: String, use24Hour: Bool) -> String {
            plain(TripDisplay.timeRange(ISODate.parse(a)!, ISODate.parse(b)!, use24Hour: use24Hour, timeZone: utc, locale: usEnglish))
        }
        #expect(range("2026-06-12T15:30:00Z", "2026-06-12T15:48:00Z", use24Hour: false) == "3:30 – 3:48 PM")
        #expect(range("2026-06-12T11:50:00Z", "2026-06-12T12:10:00Z", use24Hour: false) == "11:50 AM – 12:10 PM")
        #expect(range("2026-06-12T15:30:00Z", "2026-06-12T15:48:00Z", use24Hour: true) == "15:30 – 15:48")
    }

    @Test func movingDurationLeavesOutTheWait() {
        #expect(TripDisplay.movingDuration(duration: 420, waitSeconds: 165) == 255)
        #expect(TripDisplay.movingDuration(duration: 60, waitSeconds: 120) == 0)
        #expect(TripDisplay.byRank([3, 1, 2], rank: { $0 }) == [1, 2, 3])
    }
}
