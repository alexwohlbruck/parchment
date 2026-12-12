#if DEBUG
import Foundation

/// `-watch-fixture <name>` on the phone or the watch (31): a fixed context, guidance and plans around Grand Central, as
/// 23i's `PlatformFixture`, so the watch can be shot without a session or a server.
public nonisolated enum WatchFixture {
    public static let server = URL(string: "https://api.parchment.app")!
    public static let here = Coordinates(lat: 40.7527, lng: -73.9772)

    public static func session(deviceId: String = "fixture-watch") -> WatchSession {
        WatchSession(server: server, token: "fixture", sessionId: "fixture", handle: "magellan@parchment.app", deviceId: deviceId)
    }

    public static func context(_ name: String, now: Date = .now) -> WatchContext? {
        let account = WatchContext.Account(handle: "magellan@parchment.app", displayName: "Ferdinand Magellan", server: server)
        let settings = WatchContext.Settings(units: .imperial, language: "en-US", mode: "transit")
        switch name {
        case "home-empty":
            return WatchContext(account: account, settings: settings, sentAt: now)
        case "signed-out", "signing-in", "waiting", "watch-only":
            return nil
        default:
            var memory = TripMemory()
            memory.record(destination: work, mode: "walking", lines: [], at: now)
            return WatchContext(
                account: account, settings: settings,
                frequents: [
                    .init(id: "home", kind: .home, name: t("library.types.home"), coordinates: home, path: "/place/coords/40.6782/-73.9442"),
                    .init(id: "work", kind: .work, name: t("library.types.work"), coordinates: work, path: "/place/coords/40.7484/-73.9857"),
                ],
                favourites: [
                    .init(id: "cafe", kind: .saved, name: "Joe Coffee", subtitle: "131 W 21st St", coordinates: Coordinates(lat: 40.7420, lng: -73.9950),
                          path: "/place/coords/40.742/-73.995"),
                    .init(id: "met", kind: .saved, name: "The Metropolitan Museum of Art", subtitle: "1000 5th Ave",
                          coordinates: Coordinates(lat: 40.7794, lng: -73.9632), path: "/place/coords/40.7794/-73.9632"),
                    .init(id: "park", kind: .saved, name: "Bryant Park", subtitle: "Coffee", coordinates: Coordinates(lat: 40.7536, lng: -73.9832),
                          path: "/place/coords/40.7536/-73.9832"),
                ],
                savedStops: [.init(id: "gct", name: "Grand Central", coordinates: here)],
                recents: [
                    .init(kind: .place, title: "Russ & Daughters", subtitle: "179 E Houston St", coordinates: Coordinates(lat: 40.7223, lng: -73.9882)),
                    .init(kind: .place, title: "Brooklyn Bridge Park", subtitle: "Brooklyn", coordinates: Coordinates(lat: 40.7003, lng: -73.9967)),
                    .init(kind: .search, title: "pizza", query: "pizza"),
                ],
                friends: name == "no-friends" ? [] : friends(now: now),
                tripMemory: memory, phoneLocation: here, sentAt: now
            )
        }
    }

    /// The phone's widget fixture's friends, as the phone sends them.
    public static func friends(now: Date) -> [WatchContext.Friend] {
        [
            ("sam", "Sam Rivera", 40.7520, -73.9800, 4.0, "Midtown", 0.82),
            ("jo", "Jo Park", 40.7503, -73.9722, 12.0, "Murray Hill", nil),
            ("ada", "Ada Okafor", 40.7061, -73.9969, 35.0, "Financial District", 0.4),
            ("lee", "Lee Chen", 40.6782, -73.9442, 90.0, "Crown Heights", nil),
        ].map {
            WatchContext.Friend(handle: $0.0, name: $0.1, coordinates: Coordinates(lat: $0.2, lng: $0.3), updatedAt: now.addingTimeInterval(-$0.4 * 60),
                                place: $0.5, battery: $0.6, avatar: WatchImage.avatarKey($0.0))
        }
    }

    /// Grand Central's boards, as the phone's Nearby departures widget shows them.
    public static func stations(now: Date) -> [NearbyStation] {
        WidgetFixture.grandCentral { now.addingTimeInterval($0 * 60 + 20) }
    }

    /// What a search near Grand Central finds.
    public static func search(_ query: String) -> [WatchSearchResult] {
        [
            ("Joe Coffee", "Coffee", 40.7536, -73.9801), ("Blue Bottle Coffee", "Coffee", 40.7547, -73.9845),
            ("Grand Central Market", "Groceries", 40.7525, -73.9763), ("Pret A Manger", "Restaurant", 40.7509, -73.9781),
            ("Starbucks", "Coffee", 40.7499, -73.9763),
        ].enumerated().map { WatchSearchResult(id: "\($0.offset)", title: $0.element.0, detail: $0.element.1,
                                               coordinates: Coordinates(lat: $0.element.2, lng: $0.element.3)) }
    }

    static let home = Coordinates(lat: 40.6782, lng: -73.9442)
    public static let work = Coordinates(lat: 40.7484, lng: -73.9857)

    /// Seconds to each fixture place, as the estimates would answer.
    public static func estimate(to destination: Coordinates) -> TimeInterval {
        destination == home ? 38 * 60 : destination == work ? 16 * 60 : 12 * 60 + destination.meters(to: here) / 1.4
    }

    /// When Leave by would leave, for Home.
    public static func leave(to destination: Coordinates, now: Date) -> Date? {
        destination == home ? now.addingTimeInterval(6 * 60) : nil
    }

    /// Three choices, the second and third a few minutes slower by other streets.
    public static func routes(to destination: WatchDestination, mode: String, now: Date = .now) -> [WatchRoute] {
        let streets = ["Park Ave", "Madison Ave", "Lexington Ave"]
        return streets.enumerated().map { index, street in
            var route = route(to: destination, mode: mode, now: now, slower: TimeInterval(index * 3 * 60))
            route.via = street
            return route
        }
    }

    public static func route(to destination: WatchDestination, mode: String, now: Date = .now, slower: TimeInterval = 0) -> WatchRoute {
        let seconds = estimate(to: destination.coordinates) + slower
        let rides: [LeavePlan.Ride] = mode == "transit"
            ? [.init(bullet: LineBullet(label: "4", color: "00933C"), departs: now.addingTimeInterval(9 * 60), from: "Grand Central – 42 St")]
            : []
        let leave = mode == "transit" ? now.addingTimeInterval(6 * 60) : now
        return WatchRoute(
            plan: LeavePlan(leave: leave, arrive: leave.addingTimeInterval(seconds), mode: mode, rides: rides),
            steps: [
                .init(id: 0, maneuver: "straight", text: "Head west on E 42nd St", distance: 160),
                .init(id: 1, maneuver: "right", text: "Turn right onto Park Ave", distance: 420),
                .init(id: 2, maneuver: "left", text: "Turn left onto E 34th St", distance: 650),
                .init(id: 3, maneuver: "arrive", text: "Arrive at \(destination.name)", distance: 0),
            ],
            path: path(to: destination.coordinates)
        )
    }

    /// A café's page: open daily 7–7, rated, with a phone number.
    public static func placeDetails(_ ref: WatchPlaceRef) -> WatchPlaceDetails {
        let week = (0..<7).map { OpeningTime(day: $0, open: "07:00", close: $0 == 0 ? "15:00" : "19:00") }
        return WatchPlaceDetails(
            id: ref.id, externalIds: ["osm": "node/42"], name: ref.name, placeType: "cafe", center: ref.coordinates,
            address: Address(street1: "120 E 42nd St", locality: "New York"), phone: "+1 212 555 0142",
            openingHours: OpeningHours(regularHours: week),
            ratings: PlaceRatings(rating: AttributedValue(value: 0.9, sourceId: "fixture"), reviewCount: AttributedValue(value: 120, sourceId: "fixture")),
            timezone: "America/New_York"
        )
    }

    /// Two collections, the second shared by a friend.
    public static let collections: [WatchCollection] = [
        WatchCollection(id: "coffee", name: "Coffee to try", places: [
            .init(id: "c1", kind: .saved, name: "Joe Coffee", subtitle: "Grand Central", coordinates: Coordinates(lat: 40.7527, lng: -73.9772),
                  path: "/place/osm/node/1"),
            .init(id: "c2", kind: .saved, name: "Bluestone Lane", subtitle: "E 45th St", coordinates: Coordinates(lat: 40.7546, lng: -73.9760),
                  path: "/place/osm/node/2"),
        ]),
        WatchCollection(id: "lunch", name: "Lunch near uptown", places: [
            .init(id: "l1", kind: .saved, name: "Los Tacos No. 1", subtitle: "Times Square", coordinates: Coordinates(lat: 40.7577, lng: -73.9876),
                  path: "/place/osm/node/3"),
        ], sharedBy: "maya", writable: false),
    ]

    /// A street-grid line from Grand Central, for the map's route overlay.
    static func path(to destination: Coordinates) -> [Coordinates] {
        let middle = (here.lat + destination.lat) / 2
        return [here, Coordinates(lat: middle, lng: here.lng), Coordinates(lat: middle, lng: destination.lng), destination]
    }

    /// The steps still ahead while guiding to Work.
    public static let guidanceSteps: [WatchRoute.Step] = [
        .init(id: 1, maneuver: "right", text: "Turn right onto Park Ave", distance: 420),
        .init(id: 2, maneuver: "left", text: "Turn left onto E 34th St", distance: 650),
        .init(id: 3, maneuver: "right", text: "Turn right onto 5th Ave", distance: 90),
        .init(id: 4, maneuver: "arrive", text: "Arrive at Work", distance: 0),
    ]

    /// One guidance state per screenshot.
    public static func guidance(_ name: String, now: Date = .now) -> WatchGuidanceState? {
        let line = ActivityLine(name: "4", color: "00933C", textColor: "FFFFFF", mode: "subway")
        let arrival = now.addingTimeInterval(14 * 60)
        var state = WatchGuidanceState(active: true, mode: "walking", destination: "Work", status: "navigating", road: "Park Ave",
                                       distance: "500 ft", maneuver: "right", arrival: arrival, remaining: "14 min", progress: 0.35,
                                       muted: false, sentAt: now)
        switch name {
        case "guidance-drive":
            state.mode = "driving"
            state.distance = "0.3 mi"
            state.road = "FDR Dr N"
            state.maneuver = "keep-left"
        case "guidance-then":
            state.distance = "200 ft"
            state.thenManeuver = "left"
            state.thenRoad = "E 34th St"
        case "guidance-transit-waiting":
            state.mode = "transit"
            state.transit = .init(stage: .waiting, line: line, departure: now.addingTimeInterval(4 * 60), boardStop: "Grand Central – 42 St")
            state.headline = nil
            state.road = "Uptown · toward Woodlawn"
        case "guidance-transit-riding":
            state.mode = "transit"
            state.transit = .init(stage: .riding, line: line, stopsLeft: 3, stopsTotal: 5, alightStop: "86 St")
            state.headline = "Ride to 86 St"
            state.road = "Get off after 3 stops"
        case "guidance-get-off":
            state.mode = "transit"
            state.transit = .init(stage: .getOff, line: line, stopsLeft: 0, stopsTotal: 5, alightStop: "86 St")
            state.headline = "Get off now"
            state.road = "86 St"
        case "guidance-arrived":
            state.status = "arrived"
            state.headline = t("guidance.banner.arrived")
            state.distance = ""
            state.maneuver = "arrive"
            state.road = "Work"
            state.progress = 1
        case "guidance-stale":
            state.sentAt = now.addingTimeInterval(-120)
        case "guidance-walk":
            break
        default:
            return nil
        }
        return state
    }

    /// A drive past three turns, a state every few seconds, each turn with its prepare and now cues.
    public static func drive(now: Date = .now) -> [WatchGuidanceState] {
        let turns: [(String, String, WatchGuidanceState.Cue.Turn)] = [("right", "Park Ave", .right), ("left", "E 34th St", .left),
                                                                       ("straight", "Lexington Ave", .straight)]
        return turns.enumerated().flatMap { index, turn in
            ["600 ft", "300 ft", "50 ft"].enumerated().map { phase, distance in
                let cue: WatchGuidanceState.Cue? = switch phase {
                case 1: .init(kind: .prepare, turn: turn.2, id: "\(index):prepare")
                case 2: .init(kind: .now, turn: turn.2, id: "\(index):now")
                default: nil
                }
                return WatchGuidanceState(active: true, mode: "driving", destination: "Work", status: "navigating", road: turn.1, distance: distance,
                                          maneuver: turn.0, arrival: now.addingTimeInterval(9 * 60), remaining: "9 min",
                                          progress: Double(index * 3 + phase) / 9, muted: false, cue: cue, sentAt: now)
            }
        }
    }
}
#endif
