#if DEBUG
import ParchmentKit
import SwiftUI

/// Settings → Developer, debug builds only: the tools from `DeveloperPage.vue` that make sense in the app.
struct DeveloperPage: View {
    @Bindable private var settings = DeveloperSettings.shared

    var body: some View {
        GroupedForm {
            SettingsSection("settings.developer.gpxSimulator.title", id: "gpx-simulator") {
                Toggle(isOn: $settings.simulateNavigation) {
                    SettingsItem(title: "settings.developer.gpxSimulator.simulateNavigation",
                                 description: "settings.developer.gpxSimulator.simulateNavigationDescription", systemImage: "location.north.line")
                }
                Picker(selection: $settings.speed) {
                    ForEach(DeveloperSettings.speeds, id: \.self) { Text(verbatim: "\(Int($0))×").tag($0) }
                } label: {
                    SettingsItem(title: "settings.developer.gpxSimulator.playbackSpeed", systemImage: "gauge.with.dots.needle.67percent")
                }
                .disabled(!settings.simulateNavigation)
            }

            BuildingShadeSection()
            BatteryRunSection()

            SettingsSection("settings.developer.info.title", id: "dev-info") {
                SettingsItem(title: "settings.developer.info.modeTitle", description: "settings.developer.info.modeDescription",
                             systemImage: "hammer")
                LabeledContent { Text(verbatim: "\(AppInfo.version) (\(Self.build))") } label: {
                    RowLabel(verbatim: AppInfo.name, icon: RowIcon(systemImage: "number"))
                }
                LabeledContent { Text(verbatim: ServerStore.shared.selected.host() ?? "") } label: {
                    RowLabel("auth.signIn.server", systemImage: "server.rack")
                }
            } footer: {
                Text("settings.developer.info.description")
            }
        }
        .navigationTitle("settings.developer.title")
    }

    private static var build: String { Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "" }
}
#endif
