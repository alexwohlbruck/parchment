import Foundation
import Observation
import ParchmentKit

/// The phone's last context, shown at once on launch and kept until sign-out.
@Observable
final class WatchContextStore {
    static let shared = WatchContextStore()

    private(set) var context: WatchContext?
    /// The phone sent a context newer than this watch app reads.
    private(set) var needsPhoneUpdate = false

    private static let file = "watch-context.json"

    private let encoder: JSONEncoder = {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .millisecondsSince1970
        return encoder
    }()

    private let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .millisecondsSince1970
        return decoder
    }()

    init() {
        context = AppGroup.read(Self.file).flatMap { try? decoder.decode(WatchContext.self, from: $0) }
    }

    func receive(_ context: WatchContext) {
        needsPhoneUpdate = false
        guard context != self.context else { return }
        let frequentsChanged = context.frequents != self.context?.frequents
        self.context = context
        try? AppGroup.write(encoder.encode(context), to: Self.file)
        GlanceService.update(.nearby) { glances in
            glances.server = context.account.server
            glances.savedStops = context.savedStops.map(\.coordinates)
        }
        if frequentsChanged {
            let home = context.frequents.first { $0.kind == .home }
            GlanceService.update(.directionsHome) { glances in
                glances.home = home.map { .init(destination: WatchDestination(name: $0.name, coordinates: $0.coordinates), seconds: nil) }
            }
        }
    }

    func receiveNewerVersion() {
        needsPhoneUpdate = true
    }

    func wipe() {
        context = nil
        needsPhoneUpdate = false
        AppGroup.remove(Self.file)
    }

    #if DEBUG
    func useFixture(_ name: String) {
        context = WatchFixture.context(name)
        guard let context, let home = context.frequents.first(where: { $0.kind == .home }) else { return }
        GlanceService.update(.directionsHome) { glances in
            glances.server = context.account.server
            glances.home = .init(destination: WatchDestination(name: home.name, coordinates: home.coordinates),
                                 seconds: WatchFixture.estimate(to: home.coordinates))
        }
    }
    #endif
}
