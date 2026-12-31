import Foundation
import Testing
@testable import Parchment

struct CreditsTests {
    private let poweredBy = [CreditLink(name: "© OpenStreetMap", url: URL(string: "https://www.openstreetmap.org/copyright")!)]

    @Test func listsTheSharedGroupsAndOnlyThisAppsOwn() {
        let groups = Credits.openSource
        #expect(groups.allSatisfy { $0.platforms == nil || $0.platforms == ["ios"] })
        #expect(groups.contains { $0.platforms == ["ios"] })
        #expect(groups.contains { $0.name == nil })
    }

    @Test func countsASharedProjectOnce() {
        let shared = OpenSourceProject(name: "Bun", url: URL(string: "https://bun.sh")!, license: "MIT")
        let groups = [OpenSourceGroup(name: "A", platforms: nil, projects: [shared]), OpenSourceGroup(name: "B", platforms: nil, projects: [shared])]
        #expect(Credits.projectCount(groups) == 1)
    }

    @Test func mapDataDropsPoweredByAndRepeats() {
        let osm = MapAttribution(title: "© OpenStreetMap contributors", url: URL(string: "https://www.openstreetmap.org/copyright"))
        let tiler = MapAttribution(title: "© MapTiler", url: URL(string: "https://www.maptiler.com"))
        #expect(Credits.mapData([osm, tiler, tiler], excluding: poweredBy) == [tiler])
    }

    @Test func mapDataRestoresAClosingParenthesis() {
        let earth = MapAttribution(title: "Natural Earth (CC BY 4.0", url: nil)
        #expect(Credits.mapData([earth], excluding: poweredBy).map(\.title) == ["Natural Earth (CC BY 4.0)"])
    }

    @Test func flagCreditsLeaveOutWhatCannotBeCreditedOrLinked() {
        func row(author: String = "Zscout370", source: String = "https://commons.wikimedia.org/wiki/File:Flag.svg") -> String {
            #"{"key":"Q1414813","title":"Flag of New York City","author":"\#(author)","license":"CC BY-SA 3.0","licenseUrl":"https://creativecommons.org/licenses/by-sa/3.0/","source":"\#(source)"}"#
        }
        let body = #"{"credits":[\#(row()),\#(row(author: " ")),\#(row(source: "javascript:alert(1)")),{"key":"US"}]}"#
        #expect(FlagCredit.list(from: Data(body.utf8)).map(\.author) == ["Zscout370"])
        for other in ["", "Not found", "[]", "{}", #"{"credits":"none"}"#] {
            #expect(FlagCredit.list(from: Data(other.utf8)).isEmpty)
        }
    }

    @Test func mapAttributionsPutTheMeshCreditsFirst() {
        let sources = [MapAttribution(title: "© OpenStreetMap", url: nil), MapAttribution(title: "© Esri", url: nil)]
        let titles = MapAttribution.list(meshCredits: ["Google", "Airbus"], sources: sources).map(\.title)
        #expect(titles == ["Google", "Airbus", "© Esri", "© OpenStreetMap"])
    }
}
