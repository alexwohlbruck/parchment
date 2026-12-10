@testable import Parchment
@testable import ParchmentKit
import Testing

private typealias F = GuidanceFixtures

struct TransitFocusTests {
    private func vehicle(_ id: String, feed: String = "f1", trip: String?) -> TransitVehiclePosition {
        TransitVehiclePosition(vehicleId: id, tripId: trip, feedId: feed, position: .init(lat: 0, lng: 0), timestamp: "2026-09-09T16:00:00Z")
    }

    private func ride(route: String = "f1_A", trip: String? = "f1_trip-7", extra: [String: JSONValue] = [:]) -> TimelineSegment {
        var details: [String: JSONValue] = ["route": .object(["id": .string(route)])]
        if let trip { details["trip"] = .object(["id": .string(trip)]) }
        var segment = F.segment("transit")
        segment.transitDetails = .object(details.merging(extra) { $1 })
        return segment
    }

    @Test func stripsTheFeedPrefixAndKeepsInterchangeableLines() throws {
        let leg = try #require(TransitFocus.legs([ride(route: "f1_4", extra: [
            "routeOptions": .array([.object(["id": .string("f1_4")]), .object(["id": .string("f1_5")])]),
            "color": .string("2850AD"),
        ])]).first)
        #expect(leg.feedId == "f1" && leg.routeIds == ["4", "5"] && leg.tripId == "trip-7" && leg.color == "#2850AD")
    }

    @Test func skipsWalksRoutelessLegsAndUnprefixedRoutes() {
        var routeless = F.segment("transit")
        routeless.transitDetails = .object([:])
        let legs = TransitFocus.legs([F.segment("walking"), routeless, ride()])
        #expect(legs.map(\.segmentIndex) == [2])
        #expect(TransitFocus.legs([ride(route: "A")]).isEmpty)
    }

    @Test func groupsLinesByFeedWithoutRepeats() {
        let feeds = TransitFocus.routeIdsByFeed(TransitFocus.legs([ride(), ride(), ride(route: "f2_C")]))
        #expect(feeds.map(\.feedId) == ["f1", "f2"] && feeds.map(\.routeIds) == [["A"], ["C"]])
    }

    @Test func localTripIdStripsOnlyItsOwnFeed() {
        #expect(TransitFocus.localTripId(vehicle("v", trip: "f1_trip-7")) == "trip-7")
        #expect(TransitFocus.localTripId(vehicle("v", trip: "f2_trip-7")) == "f2_trip-7")
        #expect(TransitFocus.localTripId(vehicle("v", trip: nil)) == nil)
    }

    @Test func picksOutTheRunEachLegIsBookedOn() {
        let legs = TransitFocus.legs([ride(), ride(route: "f1_C", trip: "f1_trip-9")])
        let ids = TransitFocus.yourVehicleIds(legs, [vehicle("mine-a", trip: "f1_trip-7"), vehicle("mine-c", trip: "f1_trip-9"),
                                                     vehicle("other", trip: "f1_trip-8")])
        #expect(ids == ["mine-a", "mine-c"])
    }

    @Test func matchesPlannerRunIdsAndSubwayTripsWithoutTheirShape() {
        let planner = TransitFocus.legs([ride(route: "34_Q70+", trip: "20261108_16:20_34_4737-LG")])
        #expect(TransitFocus.yourVehicleIds(planner, [vehicle("mine", feed: "34", trip: "34_4737-LG"),
                                                      vehicle("other", feed: "34", trip: "34_4738-LG")]) == ["mine"])
        let subway = TransitFocus.legs([ride(route: "5_A", trip: "20261126_09:05_5_054550_A..S57R")])
        #expect(TransitFocus.yourVehicleIds(subway, [vehicle("mine", feed: "5", trip: "5_054550_A..S"),
                                                     vehicle("other", feed: "5", trip: "5_055900_A..S")]) == ["mine"])
    }

    @Test func isEmptyWhenNoLegCanNameARunOrNoneIsReporting() {
        #expect(TransitFocus.yourVehicleIds(TransitFocus.legs([ride(trip: nil)]), [vehicle("v", trip: "f1_trip-7")]).isEmpty)
        #expect(TransitFocus.yourVehicleIds(TransitFocus.legs([ride()]), [vehicle("v", trip: "f1_trip-99")]).isEmpty)
    }

    @Test func drawsOnlyYourVehiclesInTheirLegsColour() throws {
        let segments = [ride(extra: ["color": .string("FF0000")])]
        var mine = vehicle("mine", trip: "f1_trip-7")
        mine.routeId = "A"
        let drawing = try #require(TripVehiclesStore.drawing([mine, vehicle("other", trip: "f1_trip-8")], legs: TransitFocus.legs(segments),
                                                              segments: segments))
        #expect(drawing.vehicles.map(\.vehicleId) == ["mine"] && drawing.vehicles[0].routeColor == "#FF0000")
    }
}
