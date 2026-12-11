import Foundation

/// The share extension's queue in the App Group: it appends, the app commits and removes.
public nonisolated enum PendingSharesFile {
    static let name = "pending-shares.json"

    public static func read() -> [PendingShare] {
        AppGroup.read(name).flatMap { try? JSONDecoder().decode([PendingShare].self, from: $0) } ?? []
    }

    public static func append(_ share: PendingShare) throws {
        try write(read() + [share])
    }

    public static func remove(_ ids: Set<UUID>) {
        try? write(read().filter { !ids.contains($0.id) })
    }

    public static func clear() {
        AppGroup.remove(name)
    }

    private static func write(_ shares: [PendingShare]) throws {
        if shares.isEmpty { return AppGroup.remove(name) }
        try AppGroup.write(try JSONEncoder().encode(shares), to: name)
    }
}
