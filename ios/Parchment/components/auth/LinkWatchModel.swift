import Foundation
import ParchmentKit

/// `LinkWatch.vue`: enter the code a watch shows, see which watch is asking, then sign it in or turn it away.
@Observable
@MainActor
final class LinkWatchModel {
    enum Phase: Equatable {
        case entering
        case confirming(DeviceCodeRequest)
        case done
    }

    enum Failure: Equatable {
        /// Wrong, expired or already used: the server answers 404 for all three.
        case invalid
        case tooMany
        case failed

        var key: String {
            switch self {
            case .invalid: "watch.link.invalid"
            case .tooMany: "watch.link.tooMany"
            case .failed: "watch.link.failed"
            }
        }
    }

    nonisolated static let codeLength = 6

    var code = "" {
        didSet {
            let normalized = Self.normalize(code)
            if normalized != code { code = normalized }
        }
    }

    private(set) var phase = Phase.entering
    private(set) var failure: Failure?
    private(set) var busy = false

    private let service: DeviceCodeService

    init(code: String? = nil, service: DeviceCodeService = DeviceCodeService()) {
        self.service = service
        self.code = Self.normalize(code ?? "")
    }

    /// Spaces, dashes and case are ignored, as the server ignores them.
    nonisolated static func normalize(_ code: String) -> String {
        String(code.uppercased().filter { $0.isASCII && ($0.isLetter || $0.isNumber) }.prefix(codeLength))
    }

    var complete: Bool { code.count == Self.codeLength }

    func lookUp() async {
        guard complete, !busy else { return }
        busy = true
        failure = nil
        defer { busy = false }
        do {
            phase = .confirming(try await service.describe(code))
        } catch {
            failure = Self.failure(error, otherwise: .invalid)
        }
    }

    func approve() async {
        guard case .confirming = phase, !busy else { return }
        busy = true
        defer { busy = false }
        do {
            try await service.approve(code)
            phase = .done
        } catch {
            failure = Self.failure(error, otherwise: .failed)
            reset()
        }
    }

    /// Best effort: the code expires on its own if the server can't be told.
    func decline() async {
        guard case .confirming = phase, !busy else { return }
        busy = true
        defer { busy = false }
        try? await service.deny(code)
        reset()
    }

    private func reset() {
        phase = .entering
        code = ""
    }

    private static func failure(_ error: Error, otherwise: Failure) -> Failure {
        switch (error as? ApiError)?.statusCode {
        case 404: .invalid
        case 429: .tooMany
        default: otherwise
        }
    }
}
