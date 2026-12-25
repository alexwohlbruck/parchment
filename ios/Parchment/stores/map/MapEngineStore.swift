import Observation

/// Which engine draws the map, with the web's rules (`map.service.ts`, `ressel-access.ts`).
@Observable
final class MapEngineStore {
    static let shared = MapEngineStore()

    /// Set when Ressel did not start, so the map stays on MapLibre until it is chosen again.
    private(set) var failed = false

    @ObservationIgnored private let settings: MapSettingsStore
    @ObservationIgnored private let built: Bool
    @ObservationIgnored private let permitted: () -> Bool
    @ObservationIgnored private let report: () -> Void

    init(settings: MapSettingsStore = .shared, built: Bool = ResselEngine.factory != nil,
         permitted: @escaping () -> Bool = { AuthStore.shared.hasPermission(.only(.mapResselEngine)) },
         report: @escaping () -> Void = {
             // At launch it would be over before the app can be seen.
             LaunchCover.whenLifted {
                 BannerStore.shared.error(String(localized: "palette.commands.chooseMapEngine.arguments.engine.values.ressel.failed"))
             }
         }) {
        self.settings = settings
        self.built = built
        self.permitted = permitted
        self.report = report
    }

    /// Whether there is a choice of engine at all.
    var isOffered: Bool { built && permitted() }

    var current: MapEngineId {
        .resolve(settings.engine, permitted: permitted(), built: built, failed: failed)
    }

    func choose(_ engine: MapEngineId) {
        if engine == .ressel { failed = false }
        settings.engine = engine
    }

    func resselFailed() {
        guard !failed else { return }
        failed = true
        settings.engine = .maplibre
        report()
    }

    /// Losing the permission gives up the choice, so it does not come back by itself.
    func offerChanged(from old: Bool, to new: Bool) {
        if old && !new && settings.engine == .ressel { settings.engine = .maplibre }
    }
}
