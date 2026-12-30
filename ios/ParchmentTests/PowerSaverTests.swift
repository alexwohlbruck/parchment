import Foundation
import Testing
@testable import Parchment

/// The web's `power-saver.test.ts`, and how Low Power Mode joins the chosen level.
struct PowerSaverTests {
    private let auto = PowerSaverAuto(enabled: true)

    @Test func autoStaysOffWhileDisabled() {
        #expect(PowerSaver.fromBattery(PowerSaverAuto(), BatteryState(level: 0.05, charging: false)) == .off)
    }

    @Test func autoStaysOffWithoutABatteryReading() {
        #expect(PowerSaver.fromBattery(auto, nil) == .off)
    }

    @Test func autoStaysOffWhileCharging() {
        #expect(PowerSaver.fromBattery(auto, BatteryState(level: 0.05, charging: true)) == .off)
    }

    @Test func autoStepsUpAsTheBatteryRunsDown() {
        #expect(PowerSaver.fromBattery(auto, BatteryState(level: 0.5, charging: false)) == .off)
        #expect(PowerSaver.fromBattery(auto, BatteryState(level: 0.2, charging: false)) == .normal)
        #expect(PowerSaver.fromBattery(auto, BatteryState(level: 0.1, charging: false)) == .extreme)
    }

    @Test func keepsTheStrongerOfAChoiceAndTheBattery() {
        #expect(PowerSaver.effective(choice: .normal, fromBattery: .off, systemSaving: false) == .normal)
        #expect(PowerSaver.effective(choice: .off, fromBattery: .extreme, systemSaving: false) == .extreme)
        #expect(PowerSaver.effective(choice: .extreme, fromBattery: .normal, systemSaving: false) == .extreme)
    }

    @Test func lowPowerModeLiftsOffToNormalButNeverLowersAChoice() {
        #expect(PowerSaver.effective(choice: .off, fromBattery: .off, systemSaving: true) == .normal)
        #expect(PowerSaver.effective(choice: .extreme, fromBattery: .off, systemSaving: true) == .extreme)
    }

    @Test func onlyCountsAStepUp() {
        #expect(PowerSaver.normal > .off)
        #expect(!(PowerSaver.normal > .normal))
        #expect(!(PowerSaver.normal > .extreme))
    }

    @Test func keepsTheBasePollRateWhenOffAndSlowsItWhileSaving() {
        #expect(PowerSaver.off.pollInterval(5) == 5)
        #expect(PowerSaver.normal.pollInterval(5) > 5)
        #expect(PowerSaver.extreme.pollInterval(5) > PowerSaver.normal.pollInterval(5))
    }

    @Test @MainActor func storeKeepsTheChoiceAndAutoLevels() throws {
        let defaults = try #require(UserDefaults(suiteName: "PowerSaverTests"))
        defaults.removePersistentDomain(forName: "PowerSaverTests")
        let store = PowerStore(defaults: defaults)
        store.choice = .extreme
        store.auto.enabled = true
        store.auto.normalAt = 0.3
        let reloaded = PowerStore(defaults: defaults)
        #expect(reloaded.choice == .extreme)
        #expect(reloaded.auto == PowerSaverAuto(enabled: true, normalAt: 0.3, extremeAt: 0.1))
        #expect(reloaded.saver == .extreme)
    }
}
