import Observation

/// Which engine draws the map, with the web's rules (`map.service.ts`, `ressel-access.ts`).
@Observable
final class MapEngineStore {
    static let shared = MapEngineStore()

    /// Set when Ressel did not start, so the map stays on MapLibre until it is chosen again.
    private(set) var failed = false

    @ObservationIgnored private let settings: MapSettingsStore
    @ObservationIgnored private let built: Bool
    @ObservationIgnored private let report: () -> Void

    init(settings: MapSettingsStore = .shared, built: Bool = ResselEngine.factory != nil,
         report: @escaping () -> Void = {
             // At launch it would be over before the app can be seen.
             LaunchCover.whenLifted {
                 BannerStore.shared.error(String(localized: "palette.commands.chooseMapEngine.arguments.engine.values.ressel.failed"))
             }
         }) {
        self.settings = settings
        self.built = built
        self.report = report
    }

    /// Whether there is a choice of engine at all.
    var isOffered: Bool { built }

    var current: MapEngineId {
        .resolve(settings.engine, built: built, failed: failed)
    }

    func choose(_ engine: MapEngineId) {
        if engine == .ressel {
            guard built else { return }
            failed = false
        }
        settings.engine = engine
    }

    func resselFailed() {
        guard !failed else { return }
        failed = true
        settings.engine = .maplibre
        report()
    }
}
