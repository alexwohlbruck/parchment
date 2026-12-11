import UIKit

/// What the running build can do. The Mac Catalyst app (24g) has no Live Activities, CarPlay, picture-in-picture,
/// Control Center controls or background location recording.
nonisolated enum AppPlatform {
    #if targetEnvironment(macCatalyst)
    static let isMac = true
    #else
    static let isMac = false
    #endif

    static var recordsLocationInBackground: Bool { !isMac }

    /// A Mac, or an iPad, which takes a trackpad; a phone's settings don't offer trackpad choices.
    @MainActor static var hasTrackpad: Bool { isMac || UIDevice.current.userInterfaceIdiom == .pad }
}
