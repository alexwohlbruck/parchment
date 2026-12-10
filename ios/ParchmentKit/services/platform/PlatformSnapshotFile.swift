import Foundation

/// The snapshot in the App Group. The app writes it; the extensions only read it.
public nonisolated enum PlatformSnapshotFile {
    static let name = "platform-snapshot.json"

    public static func read() -> PlatformSnapshot? {
        AppGroup.read(name).flatMap { try? JSONDecoder().decode(PlatformSnapshot.self, from: $0) }
    }

    public static func write(_ snapshot: PlatformSnapshot) throws {
        try AppGroup.write(try JSONEncoder().encode(snapshot), to: name)
    }

    public static func clear() {
        AppGroup.remove(name)
    }
}
