import SwiftUI

/// Settings → Navigation, as `NavigationPage.vue`: the modes the rider uses, the default trip order, and routing, general
/// and per mode, Turn-by-turn and Voice.
struct NavigationPage: View {
    var section: String?

    @Bindable private var preferences = NavigationPreferencesStore.shared
    private let engines = RoutingEnginesStore.shared

    var body: some View {
        SettingsForm(section: section) {
            SettingsSection("settings.navigation.modes.title", id: "modes") {
                ForEach(NavigationPreferences.listedModeTokens, id: \.self) { token in
                    Toggle(isOn: Binding(get: { preferences.isModeEnabled(token) }, set: { preferences.setModeEnabled(token, $0) })) {
                        SettingsItem(title: LocalizedStringKey(String("directions.tripModes.\(token)")), systemImage: Self.icon(token))
                    }
                }
            } footer: {
                Text("settings.navigation.modes.description")
            }

            SettingsSection("settings.navigation.tripPreference.title", id: "trip-preference") {
                Picker(selection: Binding(get: { preferences.defaultSort }, set: { preferences.setDefaultSort($0) })) {
                    ForEach(TripRequest.sorts, id: \.self) { Text(LocalizedStringKey(String("directions.sort.\($0)"))).tag($0) }
                } label: {
                    SettingsItem(title: "settings.navigation.tripPreference.rankBy",
                                 description: "settings.navigation.tripPreference.rankByDescription", systemImage: "arrow.up.arrow.down")
                }
            }

            SettingsSection("settings.navigation.routing.title", id: "routing") {
                RoutingGeneralFields(layout: .settings)
            }

            GuidanceSettingsSections()

            VehicleSettingsSection()

            ForEach(RoutingPreferenceSlices.routingModes, id: \.self) { mode in
                SettingsSection(LocalizedStringKey(String("settings.navigation.routing.modes.\(mode)")), id: "routing-\(mode)") {
                    RoutingModeFields(mode: mode, layout: .settings)
                }
            }
        }
        .pickerStyle(.menu)
        .navigationTitle("settings.navigation.title")
        .task { await engines.refresh() }
    }

    static func icon(_ token: String) -> String {
        switch token {
        case "transit": "tram.fill"
        case "biking": "bicycle"
        case "bikeshare": "scooter"
        case "driving": "car.fill"
        default: "car.2.fill"
        }
    }
}
