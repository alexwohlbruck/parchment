import Foundation

/// The parts of the map engine the 3D bridges and tunnels need. The engine covers, mutes and carves.
protocol DeckMap: AnyObject {
    func setDecks(_ decks: Decks3d.Decks?)
    func setTunnels(_ tunnels: Decks3d.Tunnels?)
}

/// Turns the 3D bridge decks and tunnel cuts on or off, as the web's `applyDecks` does.
enum Decks3d {
    nonisolated struct Decks: Equatable, Sendable {
        var detailSource: String
        var deckSourceLayer: String
        var drawn: Bool
        var hdRoads: Bool
    }

    nonisolated struct Tunnels: Equatable, Sendable {
        var cutsURL: String
        var objects: Bool
        var surface: CSSColor?
        var concrete: CSSColor?
        var parapet: CSSColor?
    }

    nonisolated static func wanted(terrain: Bool, objects: Bool) -> Bool {
        terrain && objects
    }

    /// The style JSON with the detail source's tiles asking for deck pieces only while the decks are wanted.
    nonisolated static func style(_ json: String, controls: DeckControls.Decks, wanted: Bool) -> String {
        DeckTiles.style(json, source: controls.detailSource, param: controls.tileParam, on: wanted)
    }

    static func apply(
        terrain: Bool,
        objects: Bool,
        hdRoads: Bool,
        controls: DeckControls,
        tiles: URL,
        palette: [String: CSSColor],
        to map: DeckMap
    ) {
        guard wanted(terrain: terrain, objects: objects) else {
            map.setDecks(nil)
            map.setTunnels(nil)
            return
        }
        map.setDecks(Decks(
            detailSource: controls.decks.detailSource,
            deckSourceLayer: controls.decks.deckSourceLayer,
            drawn: objects,
            hdRoads: hdRoads
        ))
        map.setTunnels(Tunnels(
            cutsURL: StylePlaceholders.substitute(tiles: controls.tunnels.tiles, url: tiles),
            objects: objects,
            surface: palette["surface"],
            concrete: palette["concrete"],
            parapet: palette["parapet"]
        ))
    }
}
