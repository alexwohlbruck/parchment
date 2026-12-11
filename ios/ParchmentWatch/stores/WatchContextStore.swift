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
        self.context = context
        try? AppGroup.write(encoder.encode(context), to: Self.file)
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
    }
    #endif
}
