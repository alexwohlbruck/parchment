import Foundation
import Observation
import ParchmentKit

/// The watch's own guidance settings (31k), kept on the watch: *Guide on* and *Continue on this watch* per mode, and the
/// sound chosen on the trip page.
@Observable
final class WatchGuidanceSettings {
    static let shared = WatchGuidanceSettings()

    private let defaults = UserDefaults.standard
    private static let voiceKey = "watch.guidance.voice"

    /// Bumped on each change, so views reading through the accessors redraw.
    private var revision = 0

    func guideOn(_ mode: String) -> GuidanceOwner {
        _ = revision
        return defaults.string(forKey: key("guideOn", mode)).flatMap(GuidanceOwner.init(rawValue:)) ?? WatchGuidancePolicy.defaultOwner(mode)
    }

    func setGuideOn(_ owner: GuidanceOwner, for mode: String) {
        defaults.set(owner.rawValue, forKey: key("guideOn", mode))
        revision += 1
    }

    func continuesOnWatch(_ mode: String) -> Bool {
        _ = revision
        guard WatchGuidancePolicy.canContinueOnWatch(mode) else { return false }
        return defaults.object(forKey: key("continueOnWatch", mode)) as? Bool ?? WatchGuidancePolicy.continuesOnWatchByDefault(mode)
    }

    func setContinuesOnWatch(_ on: Bool, for mode: String) {
        defaults.set(on, forKey: key("continueOnWatch", mode))
        revision += 1
    }

    /// Nil until the user picks one; the default then follows the headphones.
    var voice: WatchVoice? {
        get {
            _ = revision
            return defaults.string(forKey: Self.voiceKey).flatMap(WatchVoice.init(rawValue:))
        }
        set {
            defaults.set(newValue?.rawValue, forKey: Self.voiceKey)
            revision += 1
        }
    }

    private func key(_ name: String, _ mode: String) -> String { "watch.guidance.\(name).\(TravelMode.canonical(mode))" }
}
