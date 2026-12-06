import Foundation
import Testing
@testable import Parchment

private let exportDirectory = URL(filePath: #filePath).deletingLastPathComponent().appending(path: "../../web/public/styles/v1")

private let controlsJSON = #"""
{
  "decks": { "detailSource": "detail", "deckSourceLayer": "bridge_decks", "tileParam": "decks=1" },
  "tunnels": { "tiles": "{{tiles}}/tunnel_cuts/{z}/{x}/{y}?v=1" },
  "terrain3d": {}
}
"""#

private func controls() throws -> DeckControls {
    try #require(try DeckControls.parse(controls: Data(controlsJSON.utf8)))
}

private final class FakeDeckMap: DeckMap {
    var decks: Decks3d.Decks?
    var tunnels: Decks3d.Tunnels?
    var calls: [String] = []

    func setDecks(_ decks: Decks3d.Decks?) {
        self.decks = decks
        calls.append(decks == nil ? "clear decks" : "set decks")
    }

    func setTunnels(_ tunnels: Decks3d.Tunnels?) {
        self.tunnels = tunnels
        calls.append(tunnels == nil ? "clear tunnels" : "set tunnels")
    }
}

struct DeckControlsTests {
    @Test func readsDecksAndTunnels() throws {
        let deck = try controls()
        #expect(deck.decks == .init(detailSource: "detail", deckSourceLayer: "bridge_decks", tileParam: "decks=1"))
        #expect(deck.tunnels.tiles == "{{tiles}}/tunnel_cuts/{z}/{x}/{y}?v=1")
    }

    @Test func noneWhenTheExportPredatesThem() throws {
        #expect(try DeckControls.parse(controls: Data(#"{ "terrain3d": {} }"#.utf8)) == nil)
    }

    @Test func theExportNamesASourceEveryStyleHas() throws {
        guard let data = try? Data(contentsOf: exportDirectory.appending(path: StyleManifest.fileName)) else { return }
        let manifest = try StyleManifest.parse(data)
        let name = try #require(manifest.controlsFile)
        let deck = try #require(try DeckControls.parse(controls: Data(contentsOf: exportDirectory.appending(path: name))))
        for (key, file) in manifest.styles {
            let style = try String(contentsOf: exportDirectory.appending(path: file), encoding: .utf8)
            let decked = Decks3d.style(style, controls: deck.decks, wanted: true)
            #expect(decked.contains("\(deck.decks.tileParam)\""), "\(key) has no detail tiles to add decks to")
            #expect(!DeckPalette.colors(style: style).isEmpty, "\(key) has no deck palette")
        }
    }
}

struct DeckTilesTests {
    let detail = "https://api.parchment.app/proxy/barrelman/detail/{z}/{x}/{y}?v=1&elevation=7&fixtures=1"

    @Test func addsTheParameterOnce() {
        let on = DeckTiles.url(detail, param: "decks=1", on: true)
        #expect(on == detail + "&decks=1")
        #expect(DeckTiles.url(on, param: "decks=1", on: true) == on)
    }

    @Test func removesTheParameterWherever() {
        #expect(DeckTiles.url(detail + "&decks=1", param: "decks=1", on: false) == detail)
        #expect(DeckTiles.url("https://x/detail?v=1&decks=1&campus=1", param: "decks=1", on: false) == "https://x/detail?v=1&campus=1")
        #expect(DeckTiles.url("https://x/detail?decks=1", param: "decks=1", on: false) == "https://x/detail")
        #expect(DeckTiles.url("https://x/detail?decks=10", param: "decks=1", on: false) == "https://x/detail?decks=10")
    }

    @Test func startsAQueryWhenThereIsNone() {
        #expect(DeckTiles.url("https://x/detail/{z}/{x}/{y}", param: "decks=1", on: true) == "https://x/detail/{z}/{x}/{y}?decks=1")
    }

    @Test func rewritesOnlyTheDetailSourceInTheStyle() throws {
        let style = #"{"sources":{"detail":{"type":"vector","tiles":["https://x/detail/{z}/{x}/{y}?v=1"]},"basemap":{"type":"vector","tiles":["https://x/basemap/{z}/{x}/{y}?v=1"]}},"layers":[]}"#
        let on = DeckTiles.style(style, source: "detail", param: "decks=1", on: true)
        #expect(on == #"{"sources":{"detail":{"type":"vector","tiles":["https://x/detail/{z}/{x}/{y}?v=1&decks=1"]},"basemap":{"type":"vector","tiles":["https://x/basemap/{z}/{x}/{y}?v=1"]}},"layers":[]}"#)
        #expect(DeckTiles.style(on, source: "detail", param: "decks=1", on: false) == style)
    }

    @Test func leavesAStyleWithoutTheSourceAlone() {
        let style = #"{"sources":{"globe":{"type":"vector","url":"pmtiles://x"}},"layers":[]}"#
        #expect(DeckTiles.style(style, source: "detail", param: "decks=1", on: true) == style)
    }
}

struct DeckPaletteTests {
    @Test func readsTheStyleMetadata() {
        let style = #"{"metadata":{"parchment:deck-palette":{"surface":[0.5,0.25,1],"rail":[0.1,0.2,0.3]}},"layers":[]}"#
        #expect(DeckPalette.colors(style: style) == [
            "surface": CSSColor(red: 0.5, green: 0.25, blue: 1),
            "rail": CSSColor(red: 0.1, green: 0.2, blue: 0.3),
        ])
        #expect(DeckPalette.colors(style: #"{"layers":[]}"#).isEmpty)
    }
}

struct Decks3dTests {
    let tiles = URL(string: "https://api.parchment.app/proxy/barrelman/")!
    let palette = ["surface": CSSColor(red: 0.2, green: 0.2, blue: 0.2), "parapet": CSSColor(red: 0.9, green: 0.9, blue: 0.9)]

    @Test func objectsAreOnByDefault() {
        #expect(MapSettingsStore(defaults: ephemeralDefaults()).objects3d)
    }

    @Test func wantsTerrainAndObjects() {
        #expect(Decks3d.wanted(terrain: true, objects: true))
        #expect(!Decks3d.wanted(terrain: false, objects: true))
        #expect(!Decks3d.wanted(terrain: true, objects: false))
    }

    @Test func turningOnSetsDecksAndTunnels() throws {
        let map = FakeDeckMap()
        Decks3d.apply(terrain: true, objects: true, hdRoads: false, controls: try controls(), tiles: tiles, palette: palette, to: map)
        #expect(map.decks == .init(detailSource: "detail", deckSourceLayer: "bridge_decks", drawn: true, hdRoads: false))
        #expect(map.tunnels == .init(
            cutsURL: "https://api.parchment.app/proxy/barrelman/tunnel_cuts/{z}/{x}/{y}?v=1",
            objects: true,
            surface: palette["surface"],
            concrete: nil,
            parapet: palette["parapet"]
        ))
    }

    @Test(arguments: [(false, true), (true, false)])
    func turningEitherOffClearsBoth(terrain: Bool, objects: Bool) throws {
        let map = FakeDeckMap()
        let deck = try controls()
        Decks3d.apply(terrain: true, objects: true, hdRoads: true, controls: deck, tiles: tiles, palette: [:], to: map)
        map.calls = []
        Decks3d.apply(terrain: terrain, objects: objects, hdRoads: true, controls: deck, tiles: tiles, palette: [:], to: map)
        #expect(map.calls == ["clear decks", "clear tunnels"])
        #expect(map.decks == nil && map.tunnels == nil)
    }
}
