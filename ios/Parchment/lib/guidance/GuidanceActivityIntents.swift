import AppIntents

/// What the Live Activity's buttons do, set by the app at launch. The intents run in the app's process.
@MainActor
enum GuidanceActivityActions {
    static var end: () -> Void = {}
    static var toggleMute: () -> Void = {}
}

struct EndGuidanceIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "guidance.exitShort"

    @MainActor
    func perform() async throws -> some IntentResult {
        GuidanceActivityActions.end()
        return .result()
    }
}

struct ToggleGuidanceMuteIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "guidance.background.mute"

    @MainActor
    func perform() async throws -> some IntentResult {
        GuidanceActivityActions.toggleMute()
        return .result()
    }
}
