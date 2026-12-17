import ParchmentKit
import SwiftUI

/// `BehaviorPage.vue`'s battery saver: the level, and turning it on by itself as the battery runs down.
struct BatterySaverSection: View {
    private static let normalThresholds = [0.5, 0.3, 0.2, 0.15]
    private static let extremeThresholds = [0.15, 0.1, 0.05]

    @Bindable private var power = PowerStore.shared

    var body: some View {
        SettingsSection("settings.behavior.batterySaver.title", id: BatterySaverControl.section) {
            Picker(selection: $power.choice) {
                ForEach(PowerSaver.allCases, id: \.self) { saver in
                    Text(verbatim: t("settings.behavior.batterySaver.values.\(saver.rawValue)")).tag(saver)
                }
            } label: {
                SettingsItem(title: "settings.behavior.batterySaver.level",
                             description: lowBattery ? "settings.behavior.batterySaver.lowBattery" : "settings.behavior.batterySaver.levelDescription",
                             systemImage: "leaf")
            }
            if power.battery != nil {
                Toggle(isOn: $power.auto.enabled) {
                    SettingsItem(title: "settings.behavior.batterySaver.auto",
                                 description: "settings.behavior.batterySaver.autoDescription",
                                 systemImage: "powerplug")
                }
                if power.auto.enabled {
                    threshold("settings.behavior.batterySaver.normalAt", systemImage: "battery.25percent",
                              selection: $power.auto.normalAt, levels: Self.normalThresholds)
                    threshold("settings.behavior.batterySaver.extremeAt", systemImage: "battery.0percent",
                              selection: $power.auto.extremeAt, levels: Self.extremeThresholds)
                }
            }
        }
    }

    private var lowBattery: Bool { max(power.choice, power.fromBattery) != power.choice }

    private func threshold(_ title: LocalizedStringKey, systemImage: String, selection: Binding<Double>, levels: [Double]) -> some View {
        Picker(selection: selection) {
            ForEach(levels, id: \.self) { level in
                Text(level, format: .percent).tag(level)
            }
        } label: {
            SettingsItem(title: title, systemImage: systemImage)
        }
    }
}
