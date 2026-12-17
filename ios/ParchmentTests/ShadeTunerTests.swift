#if DEBUG
import Foundation
@testable import Parchment
import ParchmentKit
import Testing

@MainActor
struct ShadeTunerTests {
    @Test func untouchedLeversLeaveTheMapAlone() {
        let tuner = ShadeTuner()
        tuner.record(tuning: ["strength": .number(0.3)], intensity: 0.1, sun: (.pi, 0.5))
        #expect(tuner.overrides.isEmpty)
        #expect(tuner.value("strength") == 0.3)
        #expect(tuner.value(ShadeTuner.sunAzimuth) == 180)
        #expect(tuner.heldSun == nil && tuner.intensityOverride == nil)
    }

    @Test func leversAndTogglesBecomeEngineOptions() {
        let tuner = ShadeTuner()
        tuner.set("strength", 0.6)
        tuner.set(ShadeTuner.intensity, 0.4)
        tuner.toggles["groundFx"] = false
        #expect(tuner.overrides == ["strength": .number(0.6), "sunShadows": .bool(false), "groundOcclusion": .bool(false)])
        #expect(tuner.intensityOverride == 0.4)
        tuner.toggles["followSun"] = false
        tuner.set(ShadeTuner.sunAzimuth, 90)
        tuner.set(ShadeTuner.sunAltitude, 30)
        #expect(abs(tuner.heldSun!.azimuth - .pi / 2) < 1e-9)
        tuner.reset()
        #expect(tuner.overrides.isEmpty)
    }
}
#endif
