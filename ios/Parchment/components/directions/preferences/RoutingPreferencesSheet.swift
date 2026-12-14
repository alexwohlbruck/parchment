import ParchmentKit
import SwiftUI

/// Route preferences in Directions, as `RoutingPreferences.vue`: General, a mode picker that follows the selected mode
/// (the last one used with All modes), that mode's fields, and Advanced's custom model. Changes re-plan at once.
struct RoutingPreferencesSheet: View {
    let selectedMode: String

    @Environment(\.dismiss) private var dismiss
    @State private var tab: String
    @State private var advanced = false
    @Bindable private var preferences = NavigationPreferencesStore.shared
    private let engines = RoutingEnginesStore.shared

    init(selectedMode: String) {
        self.selectedMode = selectedMode
        let preferred = selectedMode == SelectedMode.multi ? NavigationPreferencesStore.shared.routingTab : selectedMode
        _tab = State(initialValue: RoutingPreferenceSlices.routingModes.contains(preferred) ? preferred : SelectedMode.walking)
    }

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section("directions.preferences.general") {
                    RoutingGeneralFields(layout: .compact)
                }
                Section {
                    RoutingModeFields(mode: tab, layout: .compact)
                } header: {
                    VStack(alignment: .leading, spacing: 12) {
                        Picker("directions.preferences.title", selection: $tab) {
                            ForEach(RoutingPreferenceSlices.routingModes, id: \.self) { mode in
                                Label(t("directions.preferences.modes.\(mode)"), systemImage: Self.icon(mode)).tag(mode)
                            }
                        }
                        .pickerStyle(.segmented)
                        .labelStyle(.iconOnly)
                        .textCase(nil)
                        Text(t("directions.preferences.modes.\(tab)"))
                    }
                }
                Section {
                    DisclosureGroup("directions.preferences.advanced", isExpanded: $advanced) {
                        TextField("", text: customModel, axis: .vertical)
                            .font(.footnote.monospaced())
                            .lineLimit(4...10)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                            .accessibilityLabel(Text("directions.preferences.customModel"))
                        if let error = customModelError {
                            Text(verbatim: error).font(.footnote).foregroundStyle(.red)
                        } else {
                            Text("directions.preferences.customModel").font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                }
            }
            .navigationTitle("directions.preferences.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("general.done", role: .confirm) { dismiss() }
                }
            }
            .onChange(of: tab) { _, tab in
                if selectedMode == SelectedMode.multi { preferences.routingTab = tab }
            }
            .task { await engines.refresh() }
        }
        .sheetDetents([.medium, .large])
    }

    static func icon(_ mode: String) -> String {
        switch mode {
        case SelectedMode.biking: "bicycle"
        case SelectedMode.transit: "tram.fill"
        case SelectedMode.driving: "car.fill"
        default: "figure.walk"
        }
    }

    private var customModel: Binding<String> {
        Binding(get: { preferences.routing.general["customModelOverride"]?.stringValue ?? "" },
                set: { preferences.setPreference("customModelOverride", $0.isEmpty ? nil : .string($0), mode: SelectedMode.walking) })
    }

    private var customModelError: String? {
        let text = customModel.wrappedValue.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        guard let data = text.data(using: .utf8), let parsed = try? JSONSerialization.jsonObject(with: data, options: [.fragmentsAllowed]) else {
            return String(localized: "directions.preferences.customModelInvalid")
        }
        return parsed is [String: Any] ? nil : String(localized: "directions.preferences.customModelObject")
    }
}
