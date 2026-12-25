#if DEBUG
import Foundation
@testable import Parchment
import Testing

/// `battery-report.test.ts`.
struct BatteryReportTests {
    func reading(_ t: TimeInterval, level: Double? = 0.9, charging: Bool = false, hidden: Bool = false, fix: TimeInterval = 1) -> BatteryReport.Reading {
        .init(t: t, level: level, charging: charging, hidden: hidden, navigating: true, fixInterval: fix)
    }

    let meta = BatteryReport.Meta(saver: "off", device: "test")

    @Test func scalesTheDrainToTwentyMinutes() {
        #expect(abs(BatteryReport.drainPer20Min(start: 90, end: 87, elapsed: 600)! - 6) < 0.0001)
        #expect(BatteryReport.drainPer20Min(start: 90, end: 87, elapsed: 0) == nil)
    }

    @Test func reportsLevelsScaledDrainAndHowTheRunWasSpent() {
        let report = BatteryReport.report([
            reading(0, level: 0.9),
            reading(600, level: 0.88, hidden: true, fix: 3),
            reading(1200, level: 0.86, hidden: true, fix: 3),
        ], meta: meta)
        #expect(report.contains("20:00"))
        #expect(report.contains("Battery 90% → 86% (−4.0%) · 4.0% per 20 min"))
        #expect(report.contains("screen hidden 67%"))
        #expect(report.contains("Fix interval 1 s 33%, 3 s 67%"))
    }

    @Test func saysWhenTheLevelIsUnavailableOrCharging() {
        #expect(BatteryReport.report([reading(0, level: nil)], meta: meta).contains("Battery level unavailable"))
        #expect(BatteryReport.report([reading(0, charging: true)], meta: meta).contains("charging"))
    }
}
#endif
