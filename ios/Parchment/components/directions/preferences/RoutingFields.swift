import SwiftUI

/// Where the routing controls sit: the planner's sheet, or Settings rows with descriptions.
enum PreferenceLayout { case compact, settings }

/// The general routing fields, as `RoutingGeneralFields.vue`.
struct RoutingGeneralFields: View {
    let layout: PreferenceLayout

    @Bindable private var preferences = NavigationPreferencesStore.shared
    private let engines = RoutingEnginesStore.shared

    var body: some View {
        let values = preferences.routing.general
        if engines.engines.count > 1 {
            Picker(selection: Binding(
                get: { engines.selected(values["routingEngine"]?.stringValue)?.integrationId ?? "" },
                set: { preferences.setPreference("routingEngine", .string($0), mode: SelectedMode.walking) }
            )) {
                ForEach(engines.engines) { Text(verbatim: $0.name).tag($0.integrationId) }
            } label: {
                PreferenceLabel(field: "routingEngine", systemImage: "point.3.connected.trianglepath.dotted", layout: layout)
            }
        }
        Toggle(isOn: flag("useKnownVehicleLocations", values)) {
            PreferenceLabel(field: "knownVehicles", description: "knownVehiclesDescription", systemImage: "car", layout: layout)
        }
        Toggle(isOn: flag("useKnownParkingLocations", values)) {
            PreferenceLabel(field: "knownParking", description: "knownParkingDescription", systemImage: "parkingsign", layout: layout)
        }
        WeightRow(preference: PreferenceControls.ferries, mode: SelectedMode.walking, systemImage: "ferry", layout: layout)
    }

    private func flag(_ key: String, _ values: [String: JSONValue]) -> Binding<Bool> {
        Binding(get: { values[key]?.boolValue ?? true },
                set: { preferences.setPreference(key, .bool($0), mode: SelectedMode.walking) })
    }
}

/// One mode's routing fields, as `RoutingModeFields.vue`.
struct RoutingModeFields: View {
    let mode: String
    let layout: PreferenceLayout

    @Bindable private var preferences = NavigationPreferencesStore.shared
    private let engines = RoutingEnginesStore.shared
    private let app = AppStore.shared

    var body: some View {
        switch mode {
        case SelectedMode.walking:
            WeightRow(preference: PreferenceControls.hills, mode: mode, systemImage: "mountain.2", layout: layout)
            WeightRow(preference: PreferenceControls.litPaths, mode: mode, systemImage: "lightbulb", layout: layout)
            if supported("walkingSpeed") {
                ValueSlider(field: "walkingSpeed", systemImage: "gauge.with.dots.needle.50percent", layout: layout,
                            value: walkingSpeed, range: 0.5...(metric ? 10 : 6), step: 0.5,
                            hint: speedText(walkingSpeed.wrappedValue))
            }
            flagToggle("wheelchairAccessible", field: "wheelchair", systemImage: "figure.roll")
        case SelectedMode.biking:
            if supported("bicycleType") {
                Picker(selection: Binding(
                    get: { values["bicycleType"]?.stringValue ?? "City" },
                    set: { preferences.setPreference("bicycleType", .string($0), mode: mode) }
                )) {
                    ForEach(PreferenceControls.bicycleTypes, id: \.self) {
                        Text(LocalizedStringKey(String("directions.preferences.fields.bicycleTypes.\($0)"))).tag($0)
                    }
                } label: {
                    PreferenceLabel(field: "bicycleType", systemImage: "bicycle", layout: layout)
                }
            }
            WeightRow(preference: PreferenceControls.safetyVsSpeed, mode: mode, systemImage: "shield", layout: layout)
            WeightRow(preference: PreferenceControls.hills, mode: mode, systemImage: "mountain.2", layout: layout)
            WeightRow(preference: PreferenceControls.surfaceQuality, mode: mode, systemImage: "road.lanes", layout: layout)
            if supported("cyclingSpeed") {
                ValueSlider(field: "cyclingSpeed", systemImage: "gauge.with.dots.needle.50percent", layout: layout,
                            value: cyclingSpeed, range: (metric ? 10 : 5)...(metric ? 35 : 22), step: 1,
                            hint: speedText(cyclingSpeed.wrappedValue))
            }
        case SelectedMode.transit:
            if supported("maxWalkDistance") {
                ValueSlider(field: "maxWalking", systemImage: "figure.walk", layout: layout,
                            value: maxWalking, range: 0.1...(metric ? 10 : 6.2), step: 0.1,
                            hint: distanceText(maxWalking.wrappedValue))
            }
            if supported("maxTransfers") {
                Stepper(value: Binding(
                    get: { Int(values["maxTransfers"]?.numberValue ?? 3) },
                    set: { preferences.setPreference("maxTransfers", .number(Double($0)), mode: mode) }
                ), in: 0...10) {
                    LabeledContent {
                        Text(Int(values["maxTransfers"]?.numberValue ?? 3), format: .number).monospacedDigit()
                    } label: {
                        PreferenceLabel(field: "maxTransfers", systemImage: "arrow.left.arrow.right", layout: layout)
                    }
                }
            }
            ValueSlider(field: "arriveEarly", description: "arriveEarlyDescription", systemImage: "timer", layout: layout,
                        value: Binding(get: { preferences.transitBufferMinutes },
                                       set: { preferences.setPreference("transitBufferMinutes", .number($0), mode: mode) }),
                        range: 0...5, step: 1, hint: bufferHint)
            flagToggle("wheelchairAccessible", field: "wheelchair", systemImage: "figure.roll")
        default:
            WeightRow(preference: PreferenceControls.highways, mode: mode, systemImage: "road.lanes.curved.right", layout: layout)
            WeightRow(preference: PreferenceControls.tolls, mode: mode, systemImage: "dollarsign.circle", layout: layout)
            flagToggle("preferHOV", field: "hov", systemImage: "person.2")
        }
    }

    private var values: [String: JSONValue] { preferences.routing.merged(mode) }
    private var metric: Bool { app.unitSystem == .metric }
    private var engine: RoutingEngine? { engines.selected(preferences.routing.general["routingEngine"]?.stringValue) }

    private func supported(_ key: String) -> Bool {
        PreferenceControls.support(key, engine: engine) != .unsupported
    }

    @ViewBuilder
    private func flagToggle(_ key: String, field: String, systemImage: String) -> some View {
        if supported(key) {
            Toggle(isOn: Binding(get: { values[key]?.boolValue ?? false },
                                 set: { preferences.setPreference(key, .bool($0), mode: mode) })) {
                PreferenceLabel(field: field, systemImage: systemImage, layout: layout)
            }
        }
    }

    private var walkingSpeed: Binding<Double> {
        Binding(get: { PreferenceControls.walkingSpeed(kph: values["walkingSpeed"]?.numberValue ?? NavigationPreferences.defaultWalkingSpeedKph, metric: metric) },
                set: { preferences.setPreference("walkingSpeed", .number(PreferenceControls.walkingSpeedKph($0, metric: metric)), mode: mode) })
    }

    private var cyclingSpeed: Binding<Double> {
        Binding(get: { PreferenceControls.cyclingSpeed(kph: values["cyclingSpeed"]?.numberValue ?? 18, metric: metric) },
                set: { preferences.setPreference("cyclingSpeed", .number(PreferenceControls.cyclingSpeedKph($0, metric: metric)), mode: mode) })
    }

    private var maxWalking: Binding<Double> {
        Binding(get: { PreferenceControls.maxWalking(meters: values["maxWalkingDistance"]?.numberValue ?? 1000, metric: metric) },
                set: { preferences.setPreference("maxWalkingDistance", .number(PreferenceControls.maxWalkingMeters($0, metric: metric)), mode: mode) })
    }

    private func speedText(_ value: Double) -> String {
        Measurement(value: value, unit: metric ? UnitSpeed.kilometersPerHour : UnitSpeed.milesPerHour)
            .formatted(.measurement(width: .abbreviated, usage: .asProvided, numberFormatStyle: .number.precision(.fractionLength(0...1))))
    }

    private func distanceText(_ value: Double) -> String {
        Measurement(value: value, unit: metric ? UnitLength.kilometers : UnitLength.miles)
            .formatted(.measurement(width: .abbreviated, usage: .asProvided, numberFormatStyle: .number.precision(.fractionLength(0...1))))
    }

    private var bufferHint: String {
        let minutes = Int(preferences.transitBufferMinutes)
        return minutes == 0 ? String(localized: "directions.preferences.fields.cutItFine")
            : t("directions.preferences.fields.minutes", ["count": minutes], count: minutes)
    }
}

/// A preference's label: an icon and `directions.preferences.fields.<field>`, with its description in Settings.
struct PreferenceLabel: View {
    let field: String
    var description: String?
    let systemImage: String
    let layout: PreferenceLayout

    var body: some View {
        let title = LocalizedStringKey(String("directions.preferences.fields.\(field)"))
        switch layout {
        case .settings:
            SettingsItem(title: title, description: description.map { LocalizedStringKey(String("directions.preferences.fields.\($0)")) },
                         systemImage: systemImage)
        case .compact:
            Label { Text(title) } icon: { Image(systemName: systemImage).foregroundStyle(.secondary) }
        }
    }
}

/// A weight as a slider with its hint, or as a directional switch where the engine only takes a flag (`PreferenceRow`).
struct WeightRow: View {
    let preference: WeightPreference
    let mode: String
    let systemImage: String
    let layout: PreferenceLayout

    @Bindable private var preferences = NavigationPreferencesStore.shared
    private let engines = RoutingEnginesStore.shared

    var body: some View {
        let engine = engines.selected(preferences.routing.general["routingEngine"]?.stringValue)
        let value = preferences.routing.merged(mode)[preference.key]?.numberValue
        switch PreferenceControls.weightControl(preference, engine: engine) {
        case .range:
            let weight = value ?? preference.fallback
            VStack(alignment: .leading, spacing: 6) {
                LabeledContent {
                    Text(LocalizedStringKey(PreferenceControls.hintKey(preference.key, value: weight)))
                        .contentTransition(.numericText())
                } label: {
                    PreferenceLabel(field: preference.label, systemImage: systemImage, layout: layout)
                }
                Slider(value: Binding(get: { weight }, set: { preferences.setPreference(preference.key, .number($0), mode: mode) }),
                       in: 0...1, step: 0.01)
                if let ends = preference.endLabels {
                    HStack {
                        Text(LocalizedStringKey(String("directions.preferences.fields.\(ends.0)")))
                        Spacer()
                        Text(LocalizedStringKey(String("directions.preferences.fields.\(ends.1)")))
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }
            }
            .padding(.vertical, 4)
        case .boolean:
            Toggle(isOn: Binding(get: { preference.isChecked(value) },
                                 set: { preferences.setPreference(preference.key, .number(preference.flag($0)), mode: mode) })) {
                PreferenceLabel(field: preference.toggleLabel ?? preference.label, systemImage: systemImage, layout: layout)
            }
        case .unsupported:
            EmptyView()
        }
    }
}

/// A slider over a real value, its reading as the trailing text.
struct ValueSlider: View {
    let field: String
    var description: String?
    let systemImage: String
    let layout: PreferenceLayout
    let value: Binding<Double>
    let range: ClosedRange<Double>
    let step: Double
    let hint: String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            LabeledContent {
                Text(verbatim: hint).monospacedDigit().contentTransition(.numericText())
            } label: {
                PreferenceLabel(field: field, description: description, systemImage: systemImage, layout: layout)
            }
            Slider(value: value, in: range, step: step)
        }
        .padding(.vertical, 4)
    }
}
