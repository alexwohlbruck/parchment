import AppIntents

/// What the Live Activity's buttons do, set by the app at launch. The intents run in the app's process.
@MainActor
public enum GuidanceActivityActions {
    public static var end: () -> Void = {}
    public static var toggleMute: () -> Void = {}
}

public struct EndGuidanceIntent: LiveActivityIntent {
    public static let title: LocalizedStringResource = "guidance.exitShort"

    public init() {}

    @MainActor
    public func perform() async throws -> some IntentResult {
        GuidanceActivityActions.end()
        return .result()
    }
}

public struct ToggleGuidanceMuteIntent: LiveActivityIntent {
    public static let title: LocalizedStringResource = "guidance.background.mute"

    public init() {}

    @MainActor
    public func perform() async throws -> some IntentResult {
        GuidanceActivityActions.toggleMute()
        return .result()
    }
}
