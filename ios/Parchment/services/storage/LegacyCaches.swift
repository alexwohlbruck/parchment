import Foundation

/// The caches this build replaced: refetched rather than imported. Removing them is idempotent, so it
/// simply runs at every launch.
enum LegacyCaches {
    static func remove(paths: StoragePaths = .standard, defaults: UserDefaults = .standard) {
        try? FileManager.default.removeItem(at: paths.root.appending(path: "layers", directoryHint: .isDirectory))
        defaults.removeObject(forKey: CategoryPaletteService.key)
    }
}
