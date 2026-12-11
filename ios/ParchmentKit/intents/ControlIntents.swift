import AppIntents
import Foundation

/// Where an intent that opens the app hands its link; the app sets it at launch.
public enum AppIntentLinks {
    @MainActor public static var open: (URL) -> Void = { _ in }
}

/// The controls' intents. Controls need them in the app as well as the extension, so they run in the app, which
/// opens the link.
public struct DirectionsHomeControlIntent: AppIntent {
    public static let title: LocalizedStringResource = "platform.shortcuts.directionsHome"
    public static let isDiscoverable = false
    public static let openAppWhenRun = true

    public init() {}

    @MainActor
    public func perform() async throws -> some IntentResult {
        AppIntentLinks.open(AppLinks.directionsHome(PlatformSnapshotFile.read()))
        return .result()
    }
}

public struct SearchControlIntent: AppIntent {
    public static let title: LocalizedStringResource = "platform.shortcuts.search"
    public static let isDiscoverable = false
    public static let openAppWhenRun = true

    public init() {}

    @MainActor
    public func perform() async throws -> some IntentResult {
        AppIntentLinks.open(AppLinks.search)
        return .result()
    }
}
