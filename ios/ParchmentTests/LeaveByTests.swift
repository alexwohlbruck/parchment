import Foundation
@testable import ParchmentKit
import Testing

private var utc: Calendar {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(identifier: "UTC")!
    return calendar
}

/// Thursday 10 December 2026, at an hour UTC.
private func thursday(_ hour: Int, _ minute: Int = 0) -> Date {
    Date(timeIntervalSince1970: 1_796_860_800 + Double(hour * 3600 + minute * 60))
}

private let homePoint = Coordinates(lat: 35.21, lng: -80.86)
private let workPoint = Coordinates(lat: 35.227, lng: -80.843)
private let home = LeaveByDestination(id: "home", kind: .home, name: "Home", coordinates: homePoint, path: "/place/node/1")
private let work = LeaveByDestination(id: "work", kind: .work, name: "Work", coordinates: workPoint, path: "/place/node/2")
private let gym = LeaveByDestination(id: "gym", kind: .place, name: "Gym", coordinates: Coordinates(lat: 35.24, lng: -80.82), path: "/place/node/3")

struct LeaveByPredictionTests {
    @Test func morningsGoToWorkAndEveningsHome() {
        #expect(LeaveByPrediction.rank(now: thursday(8), here: nil, frequents: [home, work], calendar: utc).map(\.id) == ["work", "home"])
        #expect(LeaveByPrediction.rank(now: thursday(18), here: nil, frequents: [home, work], calendar: utc).map(\.id) == ["home", "work"])
    }

    @Test func whereYouAlreadyAreIsLeftOut() {
        #expect(LeaveByPrediction.rank(now: thursday(18), here: homePoint, frequents: [home, work], calendar: utc).map(\.id) == ["work"])
    }

    @Test func aHabitAtThisHourBeatsTheTimeOfDay() {
        let arrivals = (1...4).map { week in (coordinates: gym.coordinates, at: thursday(19).addingTimeInterval(-Double(week) * 7 * 86_400)) }
        let patterns = LeaveByPrediction.patterns(arrivals: arrivals, places: [(id: "gym", coordinates: gym.coordinates)], calendar: utc)
        #expect(patterns["gym"]?.reduce(0, +) == 4)
        let ranked = LeaveByPrediction.rank(now: thursday(18), here: nil, frequents: [home, work], places: [gym], patterns: patterns, calendar: utc)
        #expect(ranked.map(\.id) == ["gym", "home", "work"])
        let tomorrow = LeaveByPrediction.rank(now: thursday(18).addingTimeInterval(86_400), here: nil, frequents: [home, work], places: [gym],
                                              patterns: patterns, calendar: utc)
        #expect(tomorrow.first?.id == "home")
    }

    @Test func aSavedTripLeavingSoonComesFirst() {
        var trip = gym
        trip.id = "trip"
        trip.kind = .trip
        trip.departAt = thursday(9, 30)
        var later = trip
        later.id = "later"
        later.departAt = thursday(20)
        let ranked = LeaveByPrediction.rank(now: thursday(8), here: nil, frequents: [home, work], trips: [later, trip], calendar: utc)
        #expect(ranked.map(\.id) == ["trip", "work", "home"])
    }

    @Test func arrivalsFarFromEveryPlaceCountForNone() {
        let patterns = LeaveByPrediction.patterns(arrivals: [(coordinates: Coordinates(lat: 40, lng: -74), at: thursday(9))],
                                                  places: [(id: "work", coordinates: workPoint)], calendar: utc)
        #expect(patterns.isEmpty)
    }
}

struct LeaveByStatusTests {
    let leave = thursday(8, 51)
    let arrive = thursday(9, 14)

    @Test func countsDownThenSaysLeaveNowThenLetsGo() {
        #expect(LeaveByStatus.of(leave: leave, arrive: arrive, now: thursday(8, 45)) == .leaveIn(leave))
        #expect(LeaveByStatus.of(leave: leave, arrive: arrive, now: thursday(8, 50, )) == .leaveIn(leave))
        #expect(LeaveByStatus.of(leave: leave, arrive: arrive, now: thursday(8, 50).addingTimeInterval(30)) == .leaveNow)
        #expect(LeaveByStatus.of(leave: leave, arrive: arrive, now: thursday(8, 53)) == .leaveNow)
        #expect(LeaveByStatus.of(leave: leave, arrive: arrive, now: thursday(8, 54)) == nil)
    }

    @Test func aTripThatMustArriveByATimeSaysHowLate() {
        #expect(LeaveByStatus.of(leave: leave, arrive: arrive, arriveBy: thursday(9, 15), now: thursday(8, 55)) == .late(minutes: 3))
        #expect(LeaveByStatus.of(leave: leave, arrive: arrive, arriveBy: thursday(9, 15), now: thursday(8, 50)) == .leaveIn(leave))
    }

    @Test func changesAreTheAccentLeaveNowAndGone() {
        #expect(LeaveByStatus.changes(leave: leave, now: thursday(8, 40)) == [thursday(8, 46), thursday(8, 50), thursday(8, 53)])
        #expect(LeaveByStatus.changes(leave: leave, now: thursday(8, 52)) == [thursday(8, 53)])
    }

    @Test func reloadsWhenThePlanGoesEvery15MinutesAndRarelyOvernight() {
        #expect(LeaveByReload.next(after: thursday(8, 40), leave: leave, calendar: utc) == thursday(8, 53))
        #expect(LeaveByReload.next(after: thursday(8), leave: leave, calendar: utc) == thursday(8, 15))
        #expect(LeaveByReload.next(after: thursday(2), leave: nil, calendar: utc) == thursday(4))
    }
}

struct LeavePlanTests {
    private func response(_ json: String) throws -> LeavePlan.Response {
        try JSONDecoder().decode(LeavePlan.Response.self, from: Data(json.utf8))
    }

    private let json = """
    {"trips":[
      {"trip":{"earliestStartTime":"2026-12-10T08:57:00Z","latestEndTime":"2026-12-10T09:21:00Z","segments":[{"mode":"walking"},
        {"mode":"transit","startTime":"2026-12-10T09:01:00Z","details":{"transitDetails":{"shortName":"1346",
          "route":{"id":"mnr_2","longName":"Hudson","color":"009B3A","type":"rail"},"departureStop":{"name":"Harlem-125 St","location":{"lat":40.8,"lng":-73.9}}}}}]}},
      {"trip":{"earliestStartTime":"2026-12-10T08:51:00Z","latestEndTime":"2026-12-10T09:14:00Z","segments":[{"mode":"walking"},
        {"mode":"transit","startTime":"2026-12-10T08:55:00Z","details":{"transitDetails":{"route":{"id":"lynx_501","shortName":"Blue","color":"0072CE","type":"tram"},
          "departureStop":{"name":"7th St"}}}}]}},
      {"trip":{"earliestStartTime":"2026-12-10T08:51:00Z","latestEndTime":"2026-12-10T09:20:00Z","segments":[{"mode":"walking"}]}}
    ]}
    """

    @Test func plansAreSoonestFirstOnePerDepartureWithTheirRides() throws {
        let plans = LeavePlan.plans(try response(json), requested: "transit") { _, line, _ in LineBullet(label: line.shortName ?? "") }
        #expect(plans.count == 2)
        #expect(plans[0].rides.map(\.bullet.label) == ["Blue"])
        #expect(plans[0].rides.first?.from == "7th St")
        #expect(plans[0].mode == "transit")
        #expect(plans[1].duration == 24 * 60)
    }

    @Test func ridesAreLetteredFromTheCuratedIndexNotTheTrainNumber() throws {
        let index = BulletIndex(regions: [PortolanIndexEntry(feed: "mnr", bounds: [-75, 40, -72, 42])],
                                routes: ["mnr": ["2": PortolanBullet(label: "Hudson", color: "009B3A", shape: "rounded", mode: "regional")]])
        let plans = LeavePlan.plans(try response(json), requested: "transit") { routeId, line, at in
            index.bullet(routeId: routeId.map(PortolanBullets.localId) ?? "", shortName: line.shortName, longName: line.longName,
                         color: line.color, textColor: line.textColor, type: RouteType.Value(planner: line.type), at: at)
        }
        #expect(plans[1].rides.first?.bullet == LineBullet(label: "Hudson", color: "009B3A", shape: "rounded"))
    }
}
