import Foundation

/// `controls.json`'s `decks` and `tunnels`: where the 3D bridge decks and tunnel cuts come from.
nonisolated struct DeckControls: Decodable, Equatable, Sendable {
    struct Decks: Decodable, Equatable, Sendable {
        var detailSource: String
        var deckSourceLayer: String
        var tileParam: String
    }

    struct Tunnels: Decodable, Equatable, Sendable {
        var tiles: String
    }

    var decks: Decks
    var tunnels: Tunnels

    /// Nil for an export that predates them.
    static func parse(controls data: Data) throws -> DeckControls? {
        struct Controls: Decodable {
            var decks: Decks?
            var tunnels: Tunnels?
        }
        let controls = try JSONDecoder().decode(Controls.self, from: data)
        guard let decks = controls.decks, let tunnels = controls.tunnels else { return nil }
        return DeckControls(decks: decks, tunnels: tunnels)
    }
}
