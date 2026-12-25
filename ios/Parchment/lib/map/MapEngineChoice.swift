/// The engine that draws the map, by the names the web saves.
nonisolated enum MapEngineId: String, Sendable {
    case maplibre, ressel

    /// The engine to run: Ressel only for those allowed it, in an app built with it, and not after it failed to
    /// start; MapLibre otherwise (`resolveMapEngine`).
    static func resolve(_ requested: MapEngineId, permitted: Bool, built: Bool, failed: Bool) -> MapEngineId {
        requested == .ressel && permitted && built && !failed ? .ressel : .maplibre
    }
}

/// One map giving way to another: the old one stays on screen until the new one has drawn.
nonisolated struct MapEngineHandover: Equatable, Sendable {
    /// A new map that is still not done after this is shown as it is.
    static let patience: Duration = .seconds(10)

    private(set) var shown: MapEngineId?
    private(set) var coming: MapEngineId?

    func isMounted(_ engine: MapEngineId) -> Bool { shown == engine || coming == engine }

    mutating func want(_ engine: MapEngineId) {
        if shown == nil {
            shown = engine
        } else {
            coming = shown == engine ? nil : engine
        }
    }

    /// `engine` has drawn, or its time is up.
    mutating func arrived(_ engine: MapEngineId) {
        guard coming == engine else { return }
        shown = engine
        coming = nil
    }
}
