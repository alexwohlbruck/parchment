import Foundation
import ParchmentKit

// The web's `lib/guidance/guidance-preferences.ts` and the speech half of `lib/preferences/navigation-preferences.ts`.
// Stored values overlay the defaults key by key, so keys added since the account last saved take their default.

nonisolated enum SoundMode: String, CaseIterable, Equatable, Sendable {
    case all, alerts, silent

    /// The mode the sound button moves to next.
    var next: SoundMode {
        let all = Self.allCases
        return all[(all.firstIndex(of: self)! + 1) % all.count]
    }
}

nonisolated enum SpeedDisplay: String, CaseIterable, Equatable, Sendable {
    case both, limit, speedometer, none
}

nonisolated struct GuidancePreferences: Equatable, Sendable {
    var cameraMode = CameraMode.follow3d
    var bearingMode = BearingMode.lookAhead
    /// Per canonical travel mode: walkers mostly want quiet, drivers want every turn.
    var sound: [String: SoundMode] = ["driving": .all, "cycling": .all, "walking": .alerts]
    var autoSwitchDocks = true
    var speedDisplay = SpeedDisplay.both
    var adaptiveSpeech = true
    var vehicle = VehicleIndicators.defaultPreferences
    /// The Apple Watch taps the wrist at turns (31c).
    var watchHaptics = true
    /// The Apple Watch reminds the user when Leave by says to go (31d).
    var watchLeaveBy = false
    /// Stored keys this port doesn't read yet, kept so saving doesn't drop them.
    var unread: [String: JSONValue] = [:]

    static let defaults = GuidancePreferences()

    static func merge(_ stored: JSONValue?) -> GuidancePreferences {
        var prefs = GuidancePreferences()
        guard let root = stored?.objectValue else { return prefs }
        let known: Set<String> = ["cameraMode", "bearingMode", "sound", "autoSwitchDocks", "speedDisplay", "adaptiveSpeech", "vehicle",
                                  "watchHaptics", "watchLeaveBy"]
        if let mode = root["cameraMode"]?.stringValue.flatMap(CameraMode.init(rawValue:)) { prefs.cameraMode = mode }
        if let mode = root["bearingMode"]?.stringValue.flatMap(BearingMode.init(rawValue:)) { prefs.bearingMode = mode }
        if let sound = root["sound"]?.objectValue { prefs.sound = canonicalSound(sound) }
        if let value = root["autoSwitchDocks"]?.boolValue { prefs.autoSwitchDocks = value }
        if let display = root["speedDisplay"]?.stringValue.flatMap(SpeedDisplay.init(rawValue:)) { prefs.speedDisplay = display }
        if let value = root["adaptiveSpeech"]?.boolValue { prefs.adaptiveSpeech = value }
        if let value = root["watchHaptics"]?.boolValue { prefs.watchHaptics = value }
        if let value = root["watchLeaveBy"]?.boolValue { prefs.watchLeaveBy = value }
        for (key, value) in root["vehicle"]?.objectValue ?? [:] {
            guard let mode = PuckMode(rawValue: key), let stored = value.objectValue else { continue }
            let indicator = stored["indicator"]?.stringValue.flatMap(VehicleIndicator.init(rawValue:))
            prefs.vehicle = VehicleIndicators.withVehicle(prefs.vehicle, mode: mode, indicator: indicator, color: stored["color"]?.stringValue)
        }
        prefs.unread = root.filter { !known.contains($0.key) }
        return prefs
    }

    /// The planner's `biking` is cycling; a `cycling` entry wins over one stored under `biking`.
    private static func canonicalSound(_ stored: [String: JSONValue]) -> [String: SoundMode] {
        var sound: [String: SoundMode] = [:]
        for (mode, value) in stored.sorted(by: { $0.key == "biking" && $1.key != "biking" }) {
            if let parsed = value.stringValue.flatMap(SoundMode.init(rawValue:)) { sound[TravelMode.canonical(mode)] = parsed }
        }
        return sound
    }

    var json: JSONValue {
        .object(unread.merging([
            "cameraMode": .string(cameraMode.rawValue),
            "bearingMode": .string(bearingMode.rawValue),
            "sound": .object(sound.mapValues { .string($0.rawValue) }),
            "autoSwitchDocks": .bool(autoSwitchDocks),
            "speedDisplay": .string(speedDisplay.rawValue),
            "adaptiveSpeech": .bool(adaptiveSpeech),
            "watchHaptics": .bool(watchHaptics),
            "watchLeaveBy": .bool(watchLeaveBy),
            "vehicle": .object(Dictionary(uniqueKeysWithValues: vehicle.map {
                ($0.key.rawValue, JSONValue.object(["indicator": .string($0.value.indicator.rawValue), "color": .string($0.value.color)]))
            })),
        ]) { _, new in new })
    }

    func soundMode(for travelMode: String) -> SoundMode {
        let mode = TravelMode.canonical(travelMode)
        return sound[mode] ?? Self.defaults.sound[mode] ?? .all
    }

    mutating func setSoundMode(_ sound: SoundMode, for travelMode: String) {
        self.sound[TravelMode.canonical(travelMode)] = sound
    }

    /// The sound button: all, alerts only, silent and round again.
    mutating func cycleSoundMode(for travelMode: String) {
        setSoundMode(soundMode(for: travelMode).next, for: travelMode)
    }
}

nonisolated struct SpeechPreferences: Equatable, Sendable {
    var rate = 1.0
    /// Voice id per locale; absent or empty picks automatically.
    var voices: [String: String] = [:]

    static let defaults = SpeechPreferences()

    static func merge(_ stored: JSONValue?) -> SpeechPreferences {
        var prefs = SpeechPreferences()
        guard let root = stored?.objectValue else { return prefs }
        if let rate = root["rate"]?.numberValue { prefs.rate = rate }
        if let voices = root["voices"]?.objectValue { prefs.voices = voices.compactMapValues(\.stringValue) }
        return prefs
    }

    var json: JSONValue {
        .object(["rate": .number(rate), "voices": .object(voices.mapValues { .string($0) })])
    }

    func voice(for locale: String) -> String? {
        voices[locale]?.nilIfEmpty
    }
}
