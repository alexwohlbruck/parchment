import CoreGraphics
import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private func at(_ lng: Double, _ lat: Double) -> Coordinates { Coordinates(lat: lat, lng: lng) }
/// One degree is one hundred points, so thresholds map to easy coordinates.
private let project: Measure.Project = { CGPoint(x: $0.lng * 100, y: $0.lat * 100) }
private func click(_ lng: Double, _ lat: Double) -> Measure.Click {
    Measure.Click(coordinate: at(lng, lat), point: CGPoint(x: lng * 100, y: lat * 100))
}
private let en = Locale(identifier: "en_US")

/// The web's `placement-mode.test.ts`.
struct PlacementModeTests {
    private let desktop = PlacementMode.Media(anyFine: true, primaryCoarse: false)
    private let phone = PlacementMode.Media(anyFine: false, primaryCoarse: true)

    @Test func touchOrPencilUsesTheCrosshairWhateverIsAttached() {
        #expect(PlacementMode.for(.touch, media: desktop) == .crosshair)
        #expect(PlacementMode.for(.pencil, media: desktop) == .crosshair)
    }

    @Test func aSecondaryClickPlacesByClickEvenOnATouchscreen() {
        #expect(PlacementMode.for(.pointer, media: phone) == .tap)
    }

    @Test func withNoGestureItFallsBackToTheDevice() {
        #expect(PlacementMode.for(nil, media: phone) == .crosshair)
        #expect(PlacementMode.for(nil, media: desktop) == .tap)
        #expect(PlacementMode.for(nil, media: .init(anyFine: true, primaryCoarse: true)) == .crosshair)
    }

    @Test func theCrosshairSitsInTheMiddleOfTheMapLeftVisible() {
        #expect(PlacementMode.crosshairPoint(in: CGRect(x: 0, y: 60, width: 400, height: 340)) == CGPoint(x: 200, y: 230))
        #expect(PlacementMode.crosshairPoint(in: CGRect(x: 320, y: 24, width: 700, height: 600)) == CGPoint(x: 670, y: 324))
    }

    @Test func aSheetCoveringTheMapPinsTheCrosshairUnderTheStatusBar() {
        #expect(PlacementMode.crosshairPoint(in: CGRect(x: 0, y: 60, width: 400, height: -20)) == CGPoint(x: 200, y: 60))
    }
}

/// The web's `measure.test.ts`.
struct MeasureTests {
    @Test func aClosedPathEndsOnItsFirstPoint() {
        #expect(!Measure.isClosed([at(0, 0), at(0, 0)]))
        #expect(!Measure.isClosed([at(0, 0), at(1, 0), at(1, 1)]))
        #expect(Measure.isClosed([at(0, 0), at(1, 0), at(1, 1), at(1e-10, 0)]))
    }

    @Test func pathLengthSumsHaversineSegments() {
        let a = at(0, 0), b = at(0.001, 0), c = at(0.001, 0.001)
        let expected = GeoLine.haversineMeters(0, 0, 0, 0.001) + GeoLine.haversineMeters(0, 0.001, 0.001, 0.001)
        #expect(abs(Measure.pathLength([a, b, c]) - expected) < 1e-6)
    }

    @Test func polygonAreaClosesTheRingAndMatchesTurf() {
        #expect(Measure.polygonArea([at(0, 0), at(1, 0)]) == 0)
        // turf.area of a 0.01° square at the equator.
        let square = [at(0, 0), at(0.01, 0), at(0.01, 0.01), at(0, 0.01)]
        #expect(abs(Measure.polygonArea(square) - 1_239_202.9) < 1)
    }

    @Test func circleFormulas() {
        #expect(abs(Measure.circumference(1000) - 2 * .pi * 1000) < 1e-9)
        #expect(abs(Measure.circleArea(1000) - .pi * 1_000_000) < 1e-6)
    }

    @Test func circleRingIsClosedAtTheRadius() {
        let ring = Measure.circle(at(-80.84, 35.22), radius: 500)
        #expect(ring.count == 65 && ring.first == ring.last)
        #expect(abs(GeoLine.haversineMeters(35.22, -80.84, ring[16].lat, ring[16].lng) - 500) < 1)
    }

    @Test func closesWithinTheThreshold() {
        let points = [at(0, 0), at(1, 0), at(1, 1)]
        #expect(Measure.shouldCloseLoop(points, Measure.Click(coordinate: at(0, 0), point: CGPoint(x: 5, y: 0)), project: project, threshold: 12))
        #expect(!Measure.shouldCloseLoop(points, Measure.Click(coordinate: at(0.5, 0.5), point: CGPoint(x: 100, y: 100)), project: project, threshold: 12))
    }

    @Test func findsTheSegmentToInsertInto() throws {
        let points = [at(0, 0), at(1, 0)]
        let near = try #require(Measure.segmentToInsert(points, Measure.Click(coordinate: at(0.5, 0), point: CGPoint(x: 50, y: 2)), project: project, threshold: 12))
        #expect(near.index == 0 && abs(near.point.lng - 0.5) < 1e-9)
        #expect(Measure.segmentToInsert(points, Measure.Click(coordinate: at(0.5, 1), point: CGPoint(x: 50, y: 200)), project: project, threshold: 12) == nil)
    }

    @Test func formatsWithMagnitudeUnits() {
        #expect(Measure.formatDistance(500, .metric, locale: en) == "500 m")
        #expect(Measure.formatDistance(2000, .imperial, locale: en) == "1.24 mi")
        #expect(Measure.formatDistance(0.42, .metric, locale: en) == "0.42 m")
        #expect(Measure.formatDistance(12_345, .metric, locale: en) == "12.3 km")
        #expect(Measure.formatArea(10_000, .metric, locale: en) == "10,000 m²")
        #expect(Measure.formatArea(5000, .imperial, locale: en) == "1.24 ac")
        #expect(Measure.formatArea(3_000_000, .metric, locale: en) == "3 km²")
    }

    @Test func formatsInAFixedUnit() {
        #expect(Measure.formatDistance(1609.344, in: .yd, locale: en) == "1,760 yd")
        #expect(Measure.formatArea(4046.8564224, in: .ac, locale: en) == "1 ac")
    }
}

/// The web's `measure-click.test.ts`.
struct MeasureClickTests {
    private let open = [at(0, 0), at(1, 0), at(2, 0)]
    private let triangle = [at(0, 0), at(1, 0), at(1, 1)]
    private var closed: [Coordinates] { triangle + [at(0, 0)] }

    @Test func appendsATapAwayFromThePath() {
        #expect(MeasureClick.nextPoints(open, click(5, 5), project: project, isClosed: false) == open + [at(5, 5)])
    }

    @Test func insertsOnASegment() throws {
        let next = try #require(MeasureClick.nextPoints(open, click(0.5, 0), project: project, isClosed: false))
        #expect(next.count == 4 && abs(next[1].lng - 0.5) < 1e-5 && next[3] == open[2])
    }

    @Test func extendsRatherThanDuplicatingAVertex() {
        #expect(MeasureClick.nextPoints(open, click(1, 0), project: project, isClosed: false)?.last == at(1, 0))
    }

    @Test func closesOnTheFirstPoint() {
        let next = MeasureClick.nextPoints(triangle, click(0, 0), project: project, isClosed: false)
        #expect(next?.count == 4 && next?.last == next?.first)
    }

    @Test func aClosedPathOnlyTakesInserts() {
        #expect(MeasureClick.nextPoints(closed, click(9, 9), project: project, isClosed: true) == nil)
        #expect(MeasureClick.nextPoints(closed, click(0.5, 0), project: project, isClosed: true)?.count == 5)
    }

    @Test func appendsOffScreen() {
        #expect(MeasureClick.nextPoints(open, click(0.5, 0), project: { _ in nil }, isClosed: false) == open + [at(0.5, 0)])
    }

    @Test func crosshairActions() {
        #expect(MeasureClick.crosshairAction(open, at: click(5, 5), project: project) == .add(open + [at(5, 5)]))
        #expect(MeasureClick.crosshairAction(triangle, at: click(0.05, 0.05), project: project) == .close(triangle + [at(0, 0)]))
        #expect(MeasureClick.crosshairAction(closed, at: click(0, 0), project: project) == .open(triangle))
        #expect(MeasureClick.crosshairAction(closed, at: click(0.8, 0.3), project: project) == .none)
        if case .add(let next) = MeasureClick.crosshairAction(closed, at: click(0.5, 0), project: project) { #expect(next.count == 5) }
        else { Issue.record("expected an insert") }
    }

    @Test func touchReachesFurtherForTheFirstPoint() {
        if case .add = MeasureClick.crosshairAction(triangle, at: click(0, 0.18), project: project) {} else { Issue.record("expected add") }
        if case .close = MeasureClick.crosshairAction(triangle, at: click(0, 0.18), project: project, thresholds: .touch) {} else {
            Issue.record("expected close")
        }
    }
}

/// The web's `useMeasureUnits.test.ts`.
struct MeasureUnitsTests {
    @Test func zeroIsAPlaceholder() {
        let units = MeasureUnits(system: .metric)
        #expect(units.distance(0) == nil && units.area(0) == nil)
    }

    @Test func cyclingAdoptsTheShownUnitThenSteps() {
        var units = MeasureUnits(system: .imperial)
        #expect(units.distance(50, locale: en) == "164 ft")
        units.cycleDistance(50)
        #expect(units.distance(50, locale: en) == "54.7 yd")
        units.cycleDistance(50)
        #expect(units.distance(50, locale: en) == "0.03 mi")
        units.cycleDistance(50)
        #expect(units.distance(50, locale: en) == "164 ft")
    }

    @Test func distanceAndAreaCycleApart() {
        var units = MeasureUnits(system: .metric)
        let before = units.area(1_000_000, locale: en)
        units.cycleDistance(1000)
        #expect(units.area(1_000_000, locale: en) == before)
    }

    @Test func switchingTheSystemResetsToAutomatic() {
        var units = MeasureUnits(system: .metric)
        units.cycleDistance(50_000)
        units.system = .imperial
        #expect(units.distance(50_000, locale: en) == "31.1 mi")
    }
}

/// The web's `isochrone.test.ts`.
struct IsochroneTests {
    private func square(_ half: Double) -> IsochroneGeometry {
        .polygon([[[-half, -half], [half, -half], [half, half], [-half, half], [-half, -half]]])
    }

    private func contour(_ seconds: Double, _ geometry: IsochroneGeometry?, bucket: Int = 0, stops: Int? = nil) -> IsochroneFeature {
        IsochroneFeature(properties: .init(mode: .walk, durationSeconds: seconds, durationMinutes: seconds / 60, bucket: bucket, stops: stops),
                         geometry: geometry)
    }

    private func area(_ g: IsochroneGeometry) -> Double { GeoArea.multiPolygon(g.polygons) }

    @Test func durationsAreEvenlySpaced() {
        #expect(Isochrone.durations(maxMinutes: 30, bands: 3) == [600, 1200, 1800])
        #expect(Isochrone.durations(maxMinutes: 15, bands: 1) == [900])
        #expect(Isochrone.durations(maxMinutes: 50, bands: 3) == [1000, 2000, 3000])
        #expect(Isochrone.durations(maxMinutes: 30, bands: 0) == [])
        for bands in Isochrone.bandCounts {
            let d = Isochrone.durations(maxMinutes: Isochrone.maxMinutes, bands: bands)
            #expect(d.enumerated().allSatisfy { $0.element == d[0] * ($0.offset + 1) })
        }
    }

    @Test func opacitiesFadeOutward() {
        let o = Isochrone.opacities(5)
        #expect(zip(o, o.dropFirst()).allSatisfy { $1 < $0 })
        #expect(Isochrone.opacities(1) == [Isochrone.opacities(3)[0]])
        #expect(Isochrone.opacities(8).allSatisfy { $0 > 0.1 && $0 <= 0.5 })
    }

    @Test func modeCeilings() {
        #expect(Isochrone.maxMinutes(for: .walk) == 60)
        #expect(Isochrone.maxMinutes(for: .transit) <= 120 && Isochrone.maxMinutes(for: .transit) >= 5)
    }

    @Test func cutsNestedContoursIntoDisjointRings() {
        let nested = [contour(600, square(0.01)), contour(1200, square(0.02), bucket: 1), contour(1800, square(0.03), bucket: 2)]
        let bands = Isochrone.bands(nested)
        #expect(bands.count == 3)
        #expect(abs(bands[0].areaSquareMeters - area(square(0.01))) < 10)
        #expect(abs(bands[1].areaSquareMeters - (area(square(0.02)) - area(square(0.01)))) < 10)
        #expect(abs(bands[2].reachableAreaSquareMeters - area(square(0.03))) < 10)
        #expect(abs(bands.reduce(0) { $0 + $1.areaSquareMeters } - area(square(0.03))) < 10)
        #expect(bands[1].geometry.polygons[0].count == 2)
        #expect(bands[0].opacity > bands[2].opacity)
    }

    @Test func ordersByDurationAndSkipsEmptyContours() {
        let bands = Isochrone.bands([contour(1800, square(0.03)), contour(600, nil), contour(1200, square(0.02))])
        #expect(bands.map(\.durationSeconds) == [1200, 1800])
        #expect(bands.map(\.bucket) == [0, 1])
    }

    @Test func aFailedCutKeepsTheWholeContour() {
        let bands = Isochrone.bands([contour(600, square(0.01)), contour(1200, square(0.02))], difference: { _, _ in nil })
        #expect(abs(bands[1].areaSquareMeters - bands[1].reachableAreaSquareMeters) < 1e-6)
    }

    @Test func carriesStopsAndDrawsOutermostFirst() {
        let bands = Isochrone.bands([contour(600, square(0.01), stops: 42), contour(1200, square(0.02))])
        #expect(bands[0].stops == 42)
        #expect(Isochrone.drawOrder(bands).map(\.bucket) == [1, 0])
        #expect(Isochrone.bands([]).isEmpty)
    }
}

/// The web's `map-tools.store.test.ts`.
@MainActor
struct MapToolsStoreTests {
    private let p1 = at(-122.4194, 37.7749), p2 = at(-122.4094, 37.7849), p3 = at(-122.4294, 37.7849)

    private func store() -> MapToolsStore {
        MapToolsStore(isochrone: IsochroneStore(fetch: { _ in IsochroneResult(bands: [], meta: nil) }),
                      appStore: AppStore(defaults: UserDefaults(suiteName: UUID().uuidString)!, locale: Locale(identifier: "en_US")),
                      router: Router())
    }

    @Test func switchingToolsClearsTheOthers() {
        let s = store()
        s.setActiveTool(.measure)
        s.setMeasurePoints([p1, p2])
        s.setActiveTool(.radius)
        #expect(s.measurePoints.isEmpty)
        s.setRadiusCenter(p1)
        s.setRadiusEdge(p2)
        s.setRadiusMeters(1000)
        s.setActiveTool(.measure)
        #expect(s.radiusCenter == nil && s.radiusEdge == nil && s.radiusMeters == 0 && !s.radiusConfirmed)
    }

    @Test func undoAndRedoWalkTheHistoryToEmpty() {
        let s = store()
        s.pushMeasureState([p1])
        s.pushMeasureState([p1, p2])
        s.pushMeasureState([p1, p2, p3])
        s.undo()
        #expect(s.measurePoints == [p1, p2])
        s.undo()
        s.undo()
        #expect(s.measurePoints.isEmpty && !s.canUndo)
        s.redo()
        #expect(s.measurePoints == [p1] && s.canRedo)
    }

    @Test func closedOnlyWhenEndingOnTheFirstPoint() {
        let s = store()
        s.setMeasurePoints([p1, p2, p3])
        #expect(!s.isMeasureClosed)
        s.setMeasurePoints([p1, p2, p3, p1])
        #expect(s.isMeasureClosed)
    }

    @Test func clearingTheCentreClearsTheCircle() {
        let s = store()
        s.setRadiusCenter(p1)
        s.setRadiusEdge(p2)
        s.setRadiusCenter(p3)
        #expect(s.radiusEdge == p2)
        s.setRadiusCenter(nil)
        #expect(s.radiusEdge == nil && s.radiusMeters == 0)
    }

    @Test func dotsCloseReopenAndRemove() {
        let s = store()
        s.setActiveTool(.measure)
        s.pushMeasureState([p1, p2, p3])
        s.tapDot(.measure(0))
        #expect(s.isMeasureClosed && s.dots.count == 3)
        s.tapDot(.measure(0))
        #expect(s.measurePoints == [p1, p2, p3])
        s.tapDot(.measure(1))
        #expect(s.measurePoints == [p1, p3])
    }

    @Test func aDragIsOneStepAndMovesALoopsRepeat() {
        let s = store()
        s.setActiveTool(.measure)
        s.pushMeasureState([p1, p2, p3, p1])
        s.beginDrag(.measure(0), at: p1)
        s.moveDrag(to: p2)
        #expect(s.effectiveMeasurePoints.last == p2 && s.measurePoints.first == p1)
        s.endDrag(cancelled: false)
        #expect(s.measurePoints.first == p2 && s.measurePoints.last == p2)
        s.undo()
        #expect(s.measurePoints.first == p1)
    }

    @Test func circleTapsSetCentreThenRadius() {
        let s = store()
        s.setActiveTool(.radius)
        s.tap(click(0, 0), project: project)
        #expect(s.placing == .setRadius)
        s.tap(click(0, 0.01), project: project)
        #expect(s.radiusConfirmed && abs(s.radiusMeters - 1111.95) < 0.1 && s.placing == nil)
    }

    @Test func menuOpensMeasureThenAdds() {
        let s = store()
        s.measureFromMenu(click(0, 0), input: .pointer, project: project)
        #expect(s.activeTool == .measure && s.placementMode == .tap && s.measurePoints == [at(0, 0)])
        s.measureFromMenu(click(5, 5), input: .touch, project: project)
        #expect(s.measurePoints.count == 2 && s.placementMode == .tap)
    }

    @Test func unitsStartFromTheAppSetting() {
        let s = store()
        s.setActiveTool(.measure)
        #expect(s.units.system == .imperial)
    }
}

/// The web's `isochrone.store.test.ts`.
@MainActor
struct IsochroneStoreTests {
    private let origin = Coordinates(lat: 35.7796, lng: -78.6382)

    private final class Calls: @unchecked Sendable {
        var requests: [IsochroneRequest] = []
        var bandCount = 3
        var error: Error?
    }

    private func make(_ calls: Calls, delay: Duration = .zero) -> IsochroneStore {
        IsochroneStore(debounce: .milliseconds(30)) { request in
            calls.requests.append(request)
            if delay > .zero { try await Task.sleep(for: delay) }
            if let error = calls.error { throw error }
            let band = IsochroneBand(bucket: 0, durationSeconds: 300, durationMinutes: 5, geometry: .polygon([]),
                                     areaSquareMeters: 1, reachableAreaSquareMeters: 1, opacity: 0.5)
            return IsochroneResult(bands: Array(repeating: band, count: calls.bandCount), meta: nil)
        }
    }

    private func settle() async { try? await Task.sleep(for: .milliseconds(150)) }

    @Test func anOriginRequestsAtOnceWithEvenDurations() async {
        let calls = Calls(), store = make(calls)
        store.setOrigin(origin)
        await settle()
        #expect(calls.requests.count == 1 && calls.requests[0].durations == [300, 600, 900] && !calls.requests[0].arriveBy)
        #expect(store.status == .ready && store.bands.count == 3)
        #expect(IsochroneService.query(calls.requests[0])["arriveBy"] == nil)
        #expect(IsochroneService.query(IsochroneRequest(origin: origin, mode: .walk, durations: [300], arriveBy: true))["arriveBy"] == "true")
    }

    @Test func aSliderDragIsOneRequestButLoadsAtOnce() async {
        let calls = Calls(), store = make(calls)
        store.setOrigin(origin)
        await settle()
        store.setMaxMinutes(20)
        store.setMaxMinutes(25)
        store.setMaxMinutes(30)
        #expect(store.status == .loading)
        await settle()
        #expect(calls.requests.count == 2 && calls.requests[1].durations == [600, 1200, 1800])
    }

    @Test func controlsWaitForAnOrigin() async {
        let calls = Calls(), store = make(calls)
        store.setMode(.bike)
        store.setBandCount(5)
        await settle()
        #expect(calls.requests.isEmpty && store.status == .empty)
    }

    @Test func reachIsClampedToTheModeCeiling() {
        let store = make(Calls())
        store.setMaxMinutes(9999)
        #expect(store.maxMinutes == 60)
        for mode in IsochroneMode.allCases {
            store.setMode(mode)
            #expect(store.maxMinutes <= Isochrone.maxMinutes(for: mode))
        }
    }

    @Test func aNewerOriginSupersedesASlowRequest() async {
        let calls = Calls(), store = make(calls, delay: .milliseconds(40))
        store.setOrigin(origin)
        calls.bandCount = 2
        store.setOrigin(Coordinates(lat: 35.8, lng: -78.5))
        try? await Task.sleep(for: .milliseconds(200))
        #expect(store.bands.count == 2 && store.status == .ready)
    }

    @Test func nothingReachableIsAnError() async {
        let calls = Calls(), store = make(calls)
        calls.bandCount = 0
        store.setOrigin(origin)
        await settle()
        #expect(store.status == .error && store.failure == .unreachable)
    }

    @Test func failuresAreGenericAndRetryRecovers() async {
        let calls = Calls(), store = make(calls)
        calls.error = URLError(.notConnectedToInternet)
        store.setOrigin(origin)
        await settle()
        #expect(store.status == .error && store.failure == .generic)
        calls.error = nil
        store.retry()
        await settle()
        #expect(store.status == .ready && store.bands.count == 3)
    }

    @Test func clearingTheOriginDropsTheResult() async {
        let calls = Calls(), store = make(calls)
        store.setOrigin(origin)
        await settle()
        store.setOrigin(nil)
        #expect(store.bands.isEmpty && store.status == .empty && calls.requests.count == 1)
    }
}

/// The web's `over-buildings.ts` encoding.
struct GroundProfileTests {
    @Test func encodesDeltasPerRun() {
        #expect(GroundProfile.of([[[1, 2], [1.0000001, 2]], [[0, 0]]]) == "~10000000,20000000,0,1,0,0")
    }
}
