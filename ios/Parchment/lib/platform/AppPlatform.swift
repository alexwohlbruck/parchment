/// What the running build can do. The Mac Catalyst app (24g) has no Live Activities, CarPlay, picture-in-picture,
/// Control Center controls or background location recording.
nonisolated enum AppPlatform {
    #if targetEnvironment(macCatalyst)
    static let isMac = true
    #else
    static let isMac = false
    #endif

    static var recordsLocationInBackground: Bool { !isMac }
}
