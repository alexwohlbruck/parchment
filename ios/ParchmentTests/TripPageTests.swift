import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's trip-timeline, trip-stops, leg-heads-up, maneuver, maneuver-icon, leg-stretches, route-profile-colors,
/// route-profile-stats, route-gradient, trip-strip and saved-trip tests.
struct TripTimelineEntriesTests {
    private struct Wp: TimelineWaypoint, Equatable {
        var role: WaypointRole
        var id: String
    }

    private func entries(_ segments: [TimelineLeg], _ wps: [Wp]) -> [TimelineEntry<Wp>] {
        TripTimeline.entries(segments, waypoints: wps, origin: { Wp(role: .origin, id: "made-origin") },
                             destination: { Wp(role: .destination, id: "made-destination") }, stopLabel: "Stop")
    }

    private func describe(_ entry: TimelineEntry<Wp>) -> String {
        switch entry {
        case .waypoint(let wp, _, let after): "wp:\(wp.id)@\(after)"
        case .segment(let i): "segment:\(i)"
        case .placeStop(let stop): "place-stop:\(stop.segmentIndex)"
        case .pickup(let i, _, _, _, _): "pickup:\(i)"
        }
    }

    @Test func bracketsTheLegsAndPutsAViaAtTheEndOfItsLeg() {
        let wps = [Wp(role: .origin, id: "a"), Wp(role: .via, id: "b"), Wp(role: .destination, id: "c")]
        let list = entries([TimelineLeg(mode: "walking"), TimelineLeg(mode: "transit"), TimelineLeg(mode: "walking", legIndex: 1)], wps)
        #expect(list.map(describe) == ["wp:a@-1", "segment:0", "segment:1", "wp:b@1", "segment:2", "wp:c@2"])
    }

    @Test func makesUpTheEndsARequestDoesNotName() {
        let list = entries([TimelineLeg(mode: "walking")], [])
        #expect(describe(list.first!) == "wp:made-origin@-1")
        #expect(describe(list.last!) == "wp:made-destination@0")
    }

    @Test func addsAPickupBeforeAnOwnVehicleReachedOnFoot() {
        let bike = TimelineLeg(mode: "cycling", vehicle: "Blue bike", startLabel: "Rack")
        let list = entries([TimelineLeg(mode: "walking"), bike], [])
        #expect(list.map { describe($0).split(separator: ":")[0] } == ["wp", "segment", "pickup", "segment", "wp"])
        if case .pickup(_, _, let vehicle, let label, _) = list[2] {
            #expect(vehicle == "Blue bike" && label == "Rack")
        }
        let driven: TimelineEntry<Wp>? = TripTimeline.pickup(before: 1, in: [TimelineLeg(mode: "driving"), bike])
        #expect(driven == nil)
    }

    @Test func nothingIsPastWithoutAPositionAndTheDestinationNeverIs() {
        let list = entries([TimelineLeg(mode: "walking"), TimelineLeg(mode: "transit"), TimelineLeg(mode: "walking")], [])
        #expect(!list.contains { TripTimeline.isPast($0, current: nil, segmentCount: 3) })
        #expect(list.map { TripTimeline.isPast($0, current: 2, segmentCount: 3) } == [true, true, true, false, false])
    }

    @Test func namesHowALegIsTravelled() {
        #expect(TripTimeline.verb(mode: "biking", sharedVehicleType: nil) == "cycling")
        #expect(TripTimeline.verb(mode: "cycling", sharedVehicleType: "scooter") == "scooter")
        #expect(TripTimeline.verb(mode: "transit", sharedVehicleType: nil) == nil)
    }

    @Test func placeStopsAreThePlaceBearingBoundariesBetweenSegments() {
        var rack = Place(id: "osm/node/1")
        rack.name = AttributedValue(value: "Rack", sourceId: "osm")
        let end = { (point: Coordinates?, label: String?, place: Place?) in
            TimelineLeg(mode: "cycling", end: SegmentEnd(location: point, label: label, place: place))
        }
        let stops = TripTimeline.placeStops([end(Coordinates(lat: 1, lng: 2), "Bike parking", rack), end(Coordinates(lat: 3, lng: 4), nil, nil)],
                                            fallbackLabel: "Stop")
        #expect(stops.map(\.id) == ["0-osm/node/1"])
        #expect(stops.first?.label == "Bike parking")
        #expect(TripTimeline.placeStops([end(Coordinates(lat: 1, lng: 2), nil, rack)], fallbackLabel: "Stop").isEmpty)
        #expect(TripTimeline.placeStops([end(nil, nil, rack), end(nil, nil, nil)], fallbackLabel: "Stop").isEmpty)
        let named = TripTimeline.placeStops([end(Coordinates(lat: 1, lng: 2), nil, rack), end(nil, nil, nil)], fallbackLabel: "Stop")
        #expect(named.first?.label == "Rack")
        let unnamed = TripTimeline.placeStops([end(Coordinates(lat: 1, lng: 2), nil, Place(id: "osm/node/2")), end(nil, nil, nil)],
                                              fallbackLabel: "Parada")
        #expect(unnamed.first?.label == "Parada")
    }
}

struct LegHeadsUpTests {
    private func hazard(_ kind: String, _ start: Double, _ severity: String = "high", end: Double? = nil) -> RouteHazard {
        RouteHazard(kind: kind, severity: severity, startDistance: start, endDistance: end)
    }

    @Test func keepsOnlyWhatMattersForTheMode() {
        let hazards = [hazard("traffic_signals", 10), hazard("stop", 20), hazard("steps", 30), hazard("toll", 40)]
        #expect(LegHeadsUp.headsUp(mode: "walking", hazards).map(\.kind) == ["steps"])
        #expect(LegHeadsUp.headsUp(mode: "driving", hazards).map(\.kind) == ["toll"])
    }

    @Test func aShortPushIsNotWorthAChip() {
        let hazards = [hazard("dismount", 100, end: 105), hazard("dismount", 400, end: 450)]
        #expect(LegHeadsUp.headsUp(mode: "cycling", hazards) == [HeadsUp(kind: "dismount", at: 400, count: 1, severity: "high")])
    }

    @Test func oneChipPerKindCountedMostSevereFirst() {
        let hazards = [hazard("rail_crossing", 50, "medium"), hazard("steep_grade", 80, "high", end: 200), hazard("rail_crossing", 300, "medium")]
        #expect(LegHeadsUp.headsUp(mode: "biking", hazards)
            == [HeadsUp(kind: "steep_grade", at: 80, count: 1, severity: "high"), HeadsUp(kind: "rail_crossing", at: 50, count: 2, severity: "medium")])
    }

    @Test func countsTheAskedKindsMostCommonFirst() {
        let hazards = [hazard("crosswalk", 1), hazard("traffic_signals", 2), hazard("crosswalk", 3), hazard("steps", 4)]
        let counts = LegHeadsUp.counts(hazards, kinds: ["crosswalk", "traffic_signals"])
        #expect(counts.map(\.kind) == ["crosswalk", "traffic_signals"] && counts.map(\.count) == [2, 1])
    }
}

struct ManeuverTests {
    @Test func readsAKindFromTypeAndModifier() {
        let cases: [(String, String?, ManeuverKind)] = [
            ("turn", "left", .left), ("turn", "sharp-right", .sharpRight), ("turn", "slight-left", .slightLeft),
            ("continue", "slight-right", .keepRight), ("continue", "straight", .straight), ("destination", nil, .arrive),
            ("roundabout", nil, .roundabout), ("turn", "u-turn", .uturn), ("continue", "slight-left", .keepLeft),
            ("start", "right", .right), ("board", nil, .board),
        ]
        for (type, modifier, kind) in cases { #expect(ManeuverKind(type: type, modifier: modifier) == kind, "\(type) \(modifier ?? "")") }
    }

    @Test func drawsAForkWithTheWayNotTakenMirroredForTheLeft() {
        let right = ManeuverIcon.glyph(.keepRight)
        #expect(right.faint != nil)
        var mirrored = right
        mirrored.mirrored = true
        #expect(ManeuverIcon.glyph(.keepLeft) == mirrored)
        #expect(ManeuverIcon.glyph(.slightRight).faint == nil)
    }

    @Test func everyArrowParsesInsideItsBox() {
        for kind in ManeuverKind.allCases {
            let box = SVGPath.cgPath(ManeuverIcon.glyph(kind).d).boundingBoxOfPath
            #expect(!box.isEmpty && box.minX >= 0 && box.maxX <= 24 && box.minY >= 0 && box.maxY <= 24, "\(kind) \(box)")
        }
    }
}

struct LegStretchesTests {
    private func step(_ street: String?, _ distance: Double) -> RouteInstruction {
        RouteInstruction(type: "turn", text: "onto \(street ?? "")", distance: distance, streetName: street, modifier: "right")
    }

    private var uptown: [RouteInstruction] {
        [step(nil, 4), step(nil, 12), step(nil, 40), step("East Martin Luther King Jr Boulevard", 99), step(nil, 9),
         step("Uptown CycleLink", 146), step("Uptown CycleLink", 344), step("East 4th Street", 5), step("South Davidson Street", 410),
         step("North Davidson Street", 353), step("East 10th Street", 178), step("Little Sugar Creek Greenway", 13),
         step("East 10th Street", 685), RouteInstruction(type: "destination", text: "Arrive")]
    }

    @Test func groupsALegIntoTheStreetsYouRide() {
        let stretches = LegStretches.stretches(mode: "walking", instructions: uptown, edges: [])
        #expect(stretches.map(\.name) == ["East Martin Luther King Jr Boulevard", "Uptown CycleLink", "Davidson Street", "East 10th Street"])
        let tenth = stretches.last!
        #expect(tenth.from == 1422 && tenth.to == 2298 && tenth.exits.isEmpty)
        #expect(stretches[1].exits.map(\.streetName) == ["East 4th Street", "South Davidson Street"])
        #expect(stretches.first?.from == 0)
        #expect(zip(stretches, stretches.dropFirst()).allSatisfy { $0.to == $1.from })
    }

    @Test func findsTheStretchATravellerIsOn() {
        let stretches = LegStretches.stretches(mode: "walking", instructions: uptown, edges: [])
        #expect(LegStretches.at(stretches, offset: 0) == 0)
        #expect(LegStretches.at(stretches, offset: stretches[1].from) == 1)
        #expect(LegStretches.at(stretches, offset: 1421.9) == 2)
        #expect(LegStretches.at(stretches, offset: 9_000) == stretches.count - 1)
        #expect(LegStretches.at([], offset: 10) == -1)
    }

    @Test func takesTheMainSurfaceAndBikeFriendliness() {
        let edges = [RouteEdgeSegment(startDistance: 0, endDistance: 300, roadClass: "cycleway", bikePriority: 1.3),
                     RouteEdgeSegment(startDistance: 300, endDistance: 400, roadClass: "primary", bikePriority: 0.5)]
        let only = LegStretches.stretches(mode: "cycling", instructions: [step("Path", 400)], edges: edges)
        #expect(only.count == 1 && only[0].surface == .protected && only[0].quality?.group == "high")
    }

    @Test func classifiesMajorRoadsAndTheirLinks() {
        func surface(_ road: String) -> StretchSurface { LegStretches.surface(RouteEdgeSegment(startDistance: 0, endDistance: 1, roadClass: road)) }
        #expect(surface("primary") == .road && surface("motorway_link") == .road && surface("trunk") == .road)
        #expect(surface("residential") == .quiet && surface("road") == .unknown)
    }

    @Test func namesASustainedClimbAndWeighsComfortByLength() {
        let climb = LegStretches.stretches(mode: "walking", instructions: [step("Hill St", 200)],
                                           edges: [RouteEdgeSegment(startDistance: 0, endDistance: 200, averageSlope: 6)])
        #expect(climb.first?.climb == 6)
        #expect(LegStretches.streetKey("South Davidson Street") == LegStretches.streetKey("N Davidson Street"))
        let share = LegStretches.comfortableShare([RouteEdgeSegment(startDistance: 0, endDistance: 75, bikePriority: 1.2),
                                                   RouteEdgeSegment(startDistance: 75, endDistance: 100, bikePriority: 0.5)])
        #expect(share == 0.75)
    }
}

struct RouteProfileTests {
    private func edge(_ start: Double, _ end: Double, surface: String? = nil) -> RouteEdgeSegment {
        RouteEdgeSegment(startDistance: start, endDistance: end, surface: surface)
    }

    @Test func matchesTheServersSuitabilityRamp() {
        #expect(BikeSuitability.color(0) == "#d11a20")
        #expect(BikeSuitability.color(100) == "#1f8e48")
        #expect(BikeSuitability.color(42) == "#f67713")
        #expect(BikeSuitability.color(90, darken: 0.35) == "#306925")
        let scored = RouteProfileColors.category(.stress, RouteEdgeSegment(startDistance: 0, endDistance: 10, bikePriority: 1.3, bikeSuitability: 42))
        #expect(scored.color == BikeSuitability.color(42) && scored.group == "low")
        #expect(RouteProfileColors.category(.stress, RouteEdgeSegment(startDistance: 0, endDistance: 10, bikePriority: 1.3)).group == "very_high")
    }

    @Test func groupsBikeFacilities() {
        let groups = ["path", "track", "buffered_lane", "sharrow", "none", nil].map {
            RouteProfileColors.category(.infrastructure, RouteEdgeSegment(startDistance: 0, endDistance: 10, bikeFacility: $0)).group
        }
        #expect(groups == ["path", "protected", "lane", "shared", "none", "unknown"])
    }

    @Test func sharesDistanceLargestFirstAndSummarisesTheSplit() {
        let stats = RouteProfileStats.stats([edge(0, 60, surface: "paved"), edge(60, 80, surface: "paved_smooth"), edge(80, 100, surface: "gravel")],
                                            .surface)
        #expect(stats.map(\.key) == ["paved", "unpaved"] && stats.map(\.percentage) == [80, 20])
        let stat = { (key: String, pct: Int) in ProfileStat(key: key, labelKey: key, color: "", percentage: pct) }
        let paved = "directions.colorBy.surface.paved", gravel = "directions.colorBy.surface.gravel", dirt = "directions.colorBy.surface.dirt"
        #expect(RouteProfileStats.summary([stat(paved, 95), stat(gravel, 5)], .surface) == "Paved")
        #expect(RouteProfileStats.summary([stat(paved, 70), stat(gravel, 30)], .surface) == "Mostly paved")
        #expect(RouteProfileStats.summary([stat(paved, 60), stat(gravel, 40)], .surface) == "Paved & gravel")
        #expect(RouteProfileStats.summary([stat(paved, 50), stat(gravel, 30), stat(dirt, 20)], .surface) == "Mixed surfaces")
    }

    @Test func aRouteWithNoLengthOrEdgesIsOneColour() {
        let flat = [GradientStop(fraction: 0, color: "#abc"), GradientStop(fraction: 1, color: "#abc")]
        #expect(RouteGradient.stops([edge(0, 10, surface: "paved")], total: 0, profile: .surface, fallback: "#abc", useCase: false) == flat)
        #expect(RouteGradient.stops([], total: 100, profile: .surface, fallback: "#abc", useCase: false) == flat)
        #expect(RouteGradient.stops([edge(5, 5, surface: "paved")], total: 100, profile: .surface, fallback: "#abc", useCase: false) == flat)
    }

    @Test func blendsAcrossEachColourChangeAscending() {
        let a = RouteProfileColors.color(.surface, edge(0, 500, surface: "paved"), fallback: "#abc")
        let b = RouteProfileColors.color(.surface, edge(500, 1000, surface: "gravel"), fallback: "#abc")
        let stops = RouteGradient.stops([edge(0, 500, surface: "paved"), edge(500, 1000, surface: "gravel")], total: 1000, profile: .surface,
                                        fallback: "#abc", useCase: false)
        #expect(stops.map(\.color) == [a, a, b, b])
        #expect(stops.map(\.fraction).enumerated().allSatisfy { abs($1 - [0, 0.496, 0.504, 1][$0]) < 1e-9 })
        let gap = RouteGradient.stops([edge(400, 600, surface: "gravel")], total: 1000, profile: .surface, fallback: "#abc", useCase: false)
        #expect(gap.first?.color == "#abc" && gap.last?.color == "#abc" && Set(gap.map(\.color)).count == 2)
    }
}

struct TripStripTests {
    private let t0 = ISODate.parse("2026-11-11T15:00:00Z")!
    private func t(_ minute: Double) -> Date { t0.addingTimeInterval(minute * 60) }
    private func line(_ from: Double, _ to: Double) -> [StripPoint] {
        (0..<10).map { StripPoint(lat: 35 + Double($0) * 0.001, lng: -80, elevation: from + (to - from) * Double($0) / 9) }
    }

    private var ride: StripSegment {
        StripSegment(mode: "cycling", startTime: t(0), endTime: t(10), duration: 600, distance: 1000, geometry: line(200, 230), totalElevationGain: 30)
    }
    private var train: StripSegment {
        StripSegment(mode: "transit", startTime: t(10), endTime: t(40), duration: 1800, waitSeconds: 300, distance: 15000, geometry: line(200, 300))
    }
    private var walk: StripSegment {
        StripSegment(mode: "walking", startTime: t(40), endTime: t(50), duration: 600, distance: 500, geometry: line(220, 225), totalElevationGain: 5)
    }

    private func close(_ a: [Double], _ b: [Double]) -> Bool { a.count == b.count && zip(a, b).allSatisfy { abs($0 - $1) < 1e-9 } }

    @Test func laysLegsOutByTimeWithTheWaitSplitOff() {
        let legs = TripStrip.model([ride, train, walk]).legs
        #expect(close(legs.flatMap { [$0.x0, $0.x1, $0.xEnd] }, [0, 0.2, 0.2, 0.2, 0.7, 0.8, 0.8, 1, 1]))
        var late = walk
        late.startTime = t(50)
        late.endTime = t(50)
        #expect(close(TripStrip.model([late, ride, train]).legs.map(\.x0), [1, 0, 0.2]))
    }

    @Test func drawsElevationOnlyForPoweredLegs() {
        let profiles = TripStrip.model([ride, train, walk]).profiles
        #expect(profiles.map(\.index) == [0, 2])
        let top = profiles.flatMap { $0.points.map(\.y) }.max()!
        #expect(abs(top - 1) < 0.05)
        #expect(profiles[1].points.map(\.y).max()! < top)
        var flat = ride
        flat.totalElevationGain = 3
        #expect(TripStrip.model([flat]).profiles.isEmpty)
    }

    @Test func placesHazardsAndFollowsATraveller() {
        var hilly = walk
        hilly.hazards = [RouteHazard(kind: "steps", severity: "high", startDistance: 250)]
        let markers = TripStrip.model([ride, train, hilly]).markers
        #expect(markers.count == 1 && markers[0].index == 2 && abs(markers[0].x - 0.9) < 0.01)
        let segments = [ride, train, walk]
        #expect(abs(TripStrip.x(TripStrip.model(segments), segments, index: 0, offset: 500) - 0.1) < 1e-9)
    }

    @Test func offersProfilesAndColourRuns() {
        let edge = { (s: Double, e: Double, f: String) in RouteEdgeSegment(startDistance: s, endDistance: e, bikeFacility: f) }
        var scoredRide = ride
        scoredRide.edgeSegments = [edge(0, 300, "path"), edge(300, 500, "path"), edge(500, 1000, "none")]
        var scoredWalk = walk
        scoredWalk.edgeSegments = [edge(0, 500, "none")]
        #expect(TripStrip.profiles([scoredRide, train]) == [.stress, .infrastructure, .surface, .incline])
        #expect(TripStrip.profiles([train, scoredWalk]) == [.surface, .incline])
        #expect(TripStrip.profiles([ride, train]).isEmpty)
        let legs = TripStrip.model([scoredRide, train, scoredWalk]).legs
        let runs = TripStrip.colorRuns(scoredRide, legs[0], .infrastructure)
        #expect(close(runs.flatMap { [$0.x0, $0.x1] }, [0, 0.1, 0.1, 0.2]) && runs[0].color != runs[1].color)
        #expect(TripStrip.colorRuns(scoredWalk, legs[2], .infrastructure).isEmpty)
    }
}

struct StoredTripTests {
    private let request: [String: JSONValue] = [
        "wp": .array([.string("40.7,-74.0,Home"), .string("40.8,-73.9,Work, Floor 3")]), "mode": .string("multi"),
    ]

    @Test func keysTheSameItineraryAtTheSameTimeAndNamesIt() {
        let segments = [SignatureSegment(mode: "walking"), SignatureSegment(mode: "transit", lineName: "A")]
        let key = SavedTrips.key(request: request, segments: segments, startTime: "2026-12-02T15:00:00Z")
        #expect(key == SavedTrips.key(request: request, segments: segments, startTime: "2026-12-02T15:00:00.000Z"))
        #expect(key != SavedTrips.key(request: request, segments: segments, startTime: "2026-12-02T15:10:00Z"))
        #expect(key != SavedTrips.key(request: request, segments: [SignatureSegment(mode: "transit", lineName: "C")], startTime: "2026-12-02T15:00:00Z"))
        #expect(SavedTrips.title(request) == "Home to Work, Floor 3")
    }

    @Test func readsBackATripItStoredWithItsLegDetail() throws {
        let raw: JSONValue = .object([
            "trip": .object([
                "requestId": .string("r"), "earliestStartTime": .string("2026-12-02T15:00:00Z"), "latestEndTime": .string("2026-12-02T15:30:00Z"),
                "tripStats": .object(["totalDuration": .number(1800), "totalDistance": .number(5000)]),
                "segments": .array([.object([
                    "segmentIndex": .number(0), "mode": .string("biking"), "startTime": .string("2026-12-02T15:00:00Z"),
                    "endTime": .string("2026-12-02T15:30:00Z"), "duration": .number(1800), "distance": .number(5000),
                    "geometry": .array([.object(["lat": .number(1), "lng": .number(2), "elevation": .number(30)]),
                                        .object(["lat": .number(1.01), "lng": .number(2), "elevation": .number(40)])]),
                    "instructions": .array([.object(["type": .string("turn"), "text": .string("Turn left"), "modifier": .string("left"),
                                                     "distance": .number(100)])]),
                    "edgeSegments": .array([.object(["startDistance": .number(0), "endDistance": .number(5000), "surface": .string("paved")])]),
                ])]),
            ]),
            "rank": .number(1),
        ])
        let planned = TripResponse.mapCandidate(raw.objectValue!, index: 0)
        let stored = try #require(TripResponse.stored(planned.json.objectValue!))
        #expect(stored.id == planned.id && stored.signature == planned.signature && stored.totalDuration == 1800)
        let detail = LegDetail(stored.segments[0])
        #expect(detail.instructions.map(\.text) == ["Turn left"])
        #expect(detail.edges.first?.surface == "paved")
        #expect(detail.elevations == [30, 40])
    }
}
