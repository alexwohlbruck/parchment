import Foundation
import Testing
@testable import ParchmentKit

private let server = URL(string: "https://api.parchment.app")!
private let now = Date(timeIntervalSince1970: 1_800_000_000)
private let noda = Coordinates(lat: 35.2468, lng: -80.8040)
private let uptown = Coordinates(lat: 35.2296, lng: -80.8410)

private func bookmark(_ id: String, _ name: String, at point: Coordinates? = noda, frequent: String? = nil, icon: String? = "marker",
                      osm: String? = nil) -> WatchBookmark {
    WatchBookmark(id: id, name: name, address: "\(name) St", lat: point?.lat, lng: point?.lng, icon: icon, frequentType: frequent,
                  externalIds: osm.map { ["osm": $0] })
}

private func place(_ id: String, _ name: String, kind: WatchContext.Place.Kind = .saved) -> WatchContext.Place {
    WatchContext.Place(id: id, kind: kind, name: name, coordinates: noda, path: "/place/\(id)")
}

private func phoneContext(favourites: [WatchContext.Place] = [], recents: [WatchContext.Recent] = [],
                          friends: [WatchContext.Friend] = []) -> WatchContext {
    WatchContext(account: .init(handle: "phone-handle", displayName: "Ferdinand", server: server),
                 settings: .init(units: .metric, language: "es-ES", mode: "transit", haptics: false, leaveBy: true),
                 frequents: [place("phone-home", "Home", kind: .home)], favourites: favourites, recents: recents, friends: friends,
                 phoneLocation: uptown, sentAt: now.addingTimeInterval(-60))
}

struct WatchLibraryTests {
    @Test func frequentsComeInHomeWorkSchoolOrderWithTheirOwnNames() {
        let frequents = [
            bookmark("c", "Gym", frequent: "custom"),
            bookmark("w", "Discovery Place", frequent: "work"),
            bookmark("h", "My flat", frequent: "home"),
        ]
        let places = WatchStandalone.places(bookmarks: frequents, frequents: frequents) { $0.capitalized }
        #expect(places.frequents.map(\.id) == ["h", "w", "c"])
        #expect(places.frequents.map(\.name) == ["Home", "Work", "Gym"])
        #expect(places.frequents.map(\.kind) == [.home, .work, .custom])
        #expect(places.favourites.isEmpty)
    }

    @Test func savedPlacesSkipFrequentsAndRowsWithNoPoint() {
        let bookmarks = [
            bookmark("h", "Home", frequent: "home"),
            bookmark("a", "Amélie's", osm: "node/42"),
            bookmark("x", "Nowhere", at: nil),
            bookmark("s", "7th St Station", icon: "rail-light"),
        ]
        let places = WatchStandalone.places(bookmarks: bookmarks, frequents: [bookmarks[0]]) { $0 }
        #expect(places.favourites.map(\.id) == ["a", "s"])
        #expect(places.favourites[0].subtitle == "Amélie's St")
        #expect(places.favourites[0].path == "/place/node/42")
        #expect(places.stops.map(\.id) == ["s"])
    }
}

struct WatchMergeTests {
    @Test func nothingUntilTheServerOrThePhoneAnswers() {
        #expect(WatchStandalone.merge(server: nil, phone: nil, recents: [], sessionServer: server) == nil)
    }

    @Test func withNoPhoneTheServerRowsAndTheWatchsRecentsAreEverything() throws {
        let data = WatchServerData(handle: "magellan", units: .imperial, language: "en-US", frequents: [place("h", "Home", kind: .home)],
                                   favourites: [place("a", "Amélie's")], fetchedAt: now)
        let recent = WatchRecent(.init(kind: .search, title: "coffee", query: "coffee"), at: now)
        let context = try #require(WatchStandalone.merge(server: data, phone: nil, recents: [recent], sessionServer: server))
        #expect(context.account.handle == "magellan")
        #expect(context.account.server == server)
        #expect(context.settings.units == .imperial)
        #expect(context.frequents.map(\.id) == ["h"])
        #expect(context.favourites.map(\.id) == ["a"])
        #expect(context.recents.map(\.title) == ["coffee"])
        #expect(context.friends.isEmpty)
    }

    @Test func theServerWinsAndThePhoneAddsOnlyWhatItAloneCanDecrypt() throws {
        let data = WatchServerData(units: .imperial, language: "en-US", haptics: true, frequents: [place("h", "Home", kind: .home)],
                                   favourites: [place("a", "Amélie's")], fetchedAt: now)
        let friend = WatchContext.Friend(handle: "sam", name: "Sam", coordinates: uptown, updatedAt: now)
        let phone = phoneContext(favourites: [place("a", "Amélie's"), place("secret", "Private place")], friends: [friend])
        let context = try #require(WatchStandalone.merge(server: data, phone: phone, recents: [], sessionServer: server))
        #expect(context.frequents.map(\.id) == ["h"])
        #expect(context.favourites.map(\.id) == ["a", "secret"])
        #expect(context.settings.units == .imperial)
        #expect(context.settings.haptics)
        #expect(context.settings.leaveBy)
        #expect(context.settings.mode == "transit")
        #expect(context.friends == [friend])
        #expect(context.phoneLocation == uptown)
        #expect(context.sentAt == now)
    }

    @Test func thePhoneAloneStillFillsHomeBeforeTheServerAnswers() throws {
        let context = try #require(WatchStandalone.merge(server: nil, phone: phoneContext(), recents: [], sessionServer: server))
        #expect(context.frequents.map(\.id) == ["phone-home"])
        #expect(context.account.handle == "phone-handle")
        #expect(context.settings.language == "es-ES")
    }
}

struct WatchRecentsTests {
    private let cafe = WatchContext.Recent(kind: .place, title: "Amélie's", coordinates: noda)

    @Test func reopeningMovesARecentToTheTopWithoutACopy() {
        var list: [WatchRecent] = []
        list = WatchRecents.adding(cafe, to: list, at: now)
        list = WatchRecents.adding(.init(kind: .search, title: "coffee", query: "coffee"), to: list, at: now)
        list = WatchRecents.adding(cafe, to: list, at: now.addingTimeInterval(60))
        #expect(list.map(\.recent.title) == ["Amélie's", "coffee"])
        #expect(list[0].at == now.addingTimeInterval(60))
    }

    @Test func theListKeepsTheNewestTwenty() {
        let list = (0..<25).reduce([WatchRecent]()) { list, i in
            WatchRecents.adding(.init(kind: .search, title: "q\(i)", query: "q\(i)"), to: list, at: now)
        }
        #expect(list.count == WatchRecents.capacity)
        #expect(list.first?.recent.title == "q24")
    }

    @Test func theWatchsComeFirstAndThePhonesCopiesAreDropped() {
        let nearby = WatchContext.Recent(kind: .place, title: "Amélie's", coordinates: Coordinates(lat: noda.lat + 0.00003, lng: noda.lng))
        let phone = [nearby, .init(kind: .search, title: "COFFEE", query: "COFFEE"), .init(kind: .place, title: "Optimist Hall", coordinates: uptown)]
        let watch = [WatchRecent(cafe, at: now), WatchRecent(.init(kind: .search, title: "coffee", query: "coffee"), at: now)]
        #expect(WatchRecents.merged(watch: watch, phone: phone).map(\.title) == ["Amélie's", "coffee", "Optimist Hall"])
    }
}
