import Foundation
@testable import ParchmentKit
import Testing

struct TripMemoryTests {
    private let now = Date(timeIntervalSince1970: 1_796_860_800)
    private let work = Coordinates(lat: 40.7527, lng: -73.9772)
    private let six = WatchedLine(feedId: "nyct", routeId: "6", name: "6", bullet: LineBullet(label: "6", color: "00933C"))
    private let seven = WatchedLine(feedId: "nyct", routeId: "7", name: "7", bullet: LineBullet(label: "7", color: "B933AD"))

    @Test func remembersTheLastModeToEachDestination() {
        var memory = TripMemory()
        memory.record(destination: work, mode: "driving", lines: [], at: now)
        memory.record(destination: Coordinates(lat: work.lat + 0.0005, lng: work.lng), mode: "transit", lines: [], at: now.addingTimeInterval(60))
        #expect(memory.mode(to: work) == "transit")
        #expect(memory.destinations.count == 1)
        #expect(memory.mode(to: Coordinates(lat: 40.70, lng: -74.0)) == nil)
    }

    @Test func watchesLinesRiddenInTheLastTwoWeeksNewestFirst() {
        var memory = TripMemory()
        memory.record(destination: work, mode: "transit", lines: [six], at: now)
        memory.record(destination: work, mode: "transit", lines: [seven], at: now.addingTimeInterval(86_400))
        #expect(memory.recentLines(now: now.addingTimeInterval(2 * 86_400)).map(\.routeId) == ["7", "6"])
        #expect(memory.recentLines(now: now.addingTimeInterval(14.5 * 86_400)).map(\.routeId) == ["7"])
    }

    @Test func aLineRiddenAgainIsKeptOnceAsOfTheLatestRide() {
        var memory = TripMemory()
        memory.record(destination: work, mode: "transit", lines: [six, seven], at: now)
        memory.record(destination: work, mode: "transit", lines: [six], at: now.addingTimeInterval(13 * 86_400))
        #expect(memory.rides.map(\.line.routeId) == ["6", "7"])
        #expect(memory.recentLines(now: now.addingTimeInterval(20 * 86_400)).map(\.routeId) == ["6"])
    }
}
