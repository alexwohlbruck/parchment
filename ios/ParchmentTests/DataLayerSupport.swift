import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit

final class MemorySecureStore: SecureStore, @unchecked Sendable {
    private var items: [String: Data] = [:]
    private let lock = NSLock()

    func data(_ kind: SecretKind, account: String) -> Data? {
        lock.withLock { items["\(kind.rawValue)|\(account)"] }
    }

    func set(_ data: Data?, _ kind: SecretKind, account: String) {
        lock.withLock { items["\(kind.rawValue)|\(account)"] = data }
    }

    var isEmpty: Bool { lock.withLock { items.isEmpty } }
}

/// Fixed bytes for nonces and keys, as the vectors' `random` lists them.
final class QueuedRandom: RandomSource, @unchecked Sendable {
    private var values: [Data]
    private let lock = NSLock()

    init(_ hex: [String]) {
        values = hex.map { Data(hex: $0) }
    }

    func bytes(_ count: Int) -> Data {
        lock.withLock {
            guard !values.isEmpty else { return SystemRandom().bytes(count) }
            let next = values.removeFirst()
            precondition(next.count == count, "the vector has no \(count)-byte random value here")
            return next
        }
    }
}

func temporaryPaths() -> StoragePaths {
    StoragePaths(root: FileManager.default.temporaryDirectory.appending(path: "parchment-tests-\(UUID().uuidString)", directoryHint: .isDirectory))
}

/// Lets queued main-actor tasks run.
@MainActor func settle(_ rounds: Int = 20) async {
    for _ in 0..<rounds { await Task.yield() }
}

extension Data {
    nonisolated init(hex: String) {
        var bytes: [UInt8] = []
        var index = hex.startIndex
        while index < hex.endIndex {
            let next = hex.index(index, offsetBy: 2)
            bytes.append(UInt8(hex[index..<next], radix: 16)!)
            index = next
        }
        self.init(bytes)
    }

    nonisolated var hex: String { map { String(format: "%02x", $0) }.joined() }
}
