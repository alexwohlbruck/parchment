import ParchmentKit
import SwiftUI

/// Settings → Navigation's Turn-by-turn and Voice sections (`GuidanceSettingsSection.vue`, `SpeechSettings.vue`).
struct GuidanceSettingsSections: View {
    @Bindable private var settings = GuidanceSettingsStore.shared
    @State private var voices: [SpeechVoice] = []
    @State private var privateDataOnWatch = WatchKeySync.shared.isOn

    private static let rates = [0.75, 1, 1.15, 1.25, 1.5]
    private var language: String { AppLanguage.current.rawValue }

    private var voiceName: String {
        if let id = settings.deviceVoices[language] {
            if let voice = NeuralVoiceStore.shared.voices.first(where: { $0.id == id }) { return voice.name }
            if let voice = DeviceVoices.installed().first(where: { $0.id == id }) { return voice.name }
        }
        if let id = settings.speech.voice(for: language), let voice = voices.first(where: { $0.id == id }) { return voice.name }
        return t("guidance.settings.speechAutomatic")
    }

    var body: some View {
        SettingsSection("guidance.settings.title", id: "guidance") {
            Picker(selection: $settings.guidance.cameraMode) {
                ForEach(CameraMode.cycle, id: \.self) { Text(t("guidance.camera.modes.\($0.rawValue)")).tag($0) }
            } label: {
                SettingsItem(title: "guidance.settings.cameraMode", systemImage: "view.3d")
            }
            Picker(selection: $settings.guidance.bearingMode) {
                ForEach([BearingMode.lookAhead, .straight], id: \.self) {
                    Text(t("guidance.camera.bearing.\($0.rawValue)")).tag($0)
                }
            } label: {
                SettingsItem(title: "guidance.settings.bearingMode", systemImage: "safari")
            }
            Picker(selection: $settings.guidance.speedDisplay) {
                ForEach(SpeedDisplay.allCases, id: \.self) { Text(t("guidance.speed.displays.\($0.rawValue)")).tag($0) }
            } label: {
                SettingsItem(title: "guidance.settings.speedDisplay", description: "guidance.settings.speedDisplayDescription",
                             systemImage: "gauge.with.needle")
            }
            if AuthStore.shared.hasPermission(.only(.premiumNavigation)) {
                Toggle(isOn: $settings.guidance.autoSwitchDocks) {
                    SettingsItem(title: "guidance.settings.autoSwitchDocks", description: "guidance.settings.autoSwitchDocksDescription",
                                 systemImage: "bicycle")
                }
            }
        }

        if WatchLinkService.shared.hasWatch {
            SettingsSection("watch.sessions.appleWatch", id: "watch") {
                Toggle(isOn: $settings.guidance.watchHaptics) {
                    SettingsItem(title: "watch.settings.haptics", systemImage: "applewatch.radiowaves.left.and.right")
                }
                Toggle(isOn: $settings.guidance.watchLeaveBy) {
                    SettingsItem(title: "watch.settings.leaveBy", systemImage: "figure.walk.departure")
                }
                Toggle(isOn: $privateDataOnWatch) {
                    SettingsItem(title: "watch.keys.toggle", description: "watch.keys.detail", systemImage: "lock.applewatch")
                }
            }
            .onChange(of: privateDataOnWatch) { _, on in WatchKeySync.shared.isOn = on }
            .onChange(of: settings.guidance.watchHaptics) { WatchLinkService.shared.republish() }
            .onChange(of: settings.guidance.watchLeaveBy) { WatchLinkService.shared.republish() }
        }

        SettingsSection("guidance.vehicle.title", id: "location-marker") {
            ForEach(VehicleIndicators.puckModes, id: \.self) { mode in
                NavigationLink {
                    MarkerPage(mode: mode)
                } label: {
                    LabeledContent {
                        MarkerSwatch(choice: VehicleIndicators.choice(settings.guidance.vehicle, travelMode: mode.rawValue))
                    } label: {
                        SettingsItem(title: Text(t("guidance.vehicle.modes.\(mode.rawValue)")), systemImage: mode.symbol)
                    }
                }
            }
        } footer: {
            Text("guidance.vehicle.description")
        }

        SettingsSection("guidance.settings.voiceTitle", id: "voice") {
            NavigationLink {
                VoicePage()
            } label: {
                LabeledContent {
                    Text(verbatim: voiceName)
                } label: {
                    SettingsItem(title: "guidance.settings.speechVoice", systemImage: "speaker.wave.2")
                }
            }
            Picker(selection: $settings.speech.rate) {
                ForEach(Self.rates, id: \.self) { Text(verbatim: "\($0.formatted())×").tag($0) }
            } label: {
                SettingsItem(title: "guidance.settings.speechRate", description: "guidance.settings.speechRateDescription",
                             systemImage: "waveform")
            }
            Toggle(isOn: $settings.guidance.adaptiveSpeech) {
                SettingsItem(title: "guidance.settings.adaptiveSpeech", description: "guidance.settings.adaptiveSpeechDescription",
                             systemImage: "hare")
            }
            Button {
                GuidanceVoiceController.shared.preview(t("guidance.settings.speechSample"))
            } label: {
                RowLabel("guidance.settings.speechPreview", systemImage: "play.circle")
            }
        }
        .task { voices = await SpeechCatalogService.shared.voices(language: language) }
    }

}

private extension PuckMode {
    var symbol: String {
        switch self {
        case .driving: "car"
        case .cycling: "bicycle"
        case .walking: "figure.walk"
        }
    }
}

private extension String {
    var swatch: Color {
        let color = CSSColor(self) ?? CSSColor(red: 0, green: 0, blue: 0)
        return Color(red: color.red, green: color.green, blue: color.blue)
    }
}

/// A mode's marker and colour as the row's trailing value (`VehicleThumbnail.vue`).
private struct MarkerSwatch: View {
    let choice: VehicleChoice

    var body: some View {
        HStack(spacing: 6) {
            Text(t("guidance.vehicle.indicators.\(choice.indicator.rawValue)"))
            Circle()
                .fill(choice.color.swatch)
                .overlay(Circle().strokeBorder(.primary.opacity(0.15), lineWidth: 1))
                .frame(width: 14, height: 14)
        }
    }
}

/// One mode's marker and colour (`VehiclePicker.vue`).
private struct MarkerPage: View {
    let mode: PuckMode
    @Bindable private var settings = GuidanceSettingsStore.shared

    private var choice: VehicleChoice { VehicleIndicators.choice(settings.guidance.vehicle, travelMode: mode.rawValue) }
    private var indicators: [VehicleIndicator] { VehicleIndicators.indicators[mode] ?? [] }

    var body: some View {
        GroupedForm {
            if indicators.count > 1 {
                Section {
                    Picker(selection: Binding(get: { choice.indicator }, set: { set(indicator: $0) })) {
                        ForEach(indicators, id: \.self) {
                            Text(t("guidance.vehicle.indicators.\($0.rawValue)")).tag($0)
                        }
                    } label: {
                        EmptyView()
                    }
                    .pickerStyle(.inline)
                    .labelsHidden()
                }
            }
            Section("guidance.vehicle.color") {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 8)) {
                    ForEach(VehicleIndicators.colors, id: \.self) { hex in
                        let selected = choice.color == hex
                        Button { set(color: hex) } label: {
                            Circle()
                                .fill(hex.swatch)
                                .overlay(Circle().strokeBorder(.primary.opacity(0.15), lineWidth: 1))
                                .padding(selected ? 4 : 0)
                                .overlay(Circle().strokeBorder(selected ? Color.primary : .clear, lineWidth: 2))
                                .frame(width: 32, height: 32)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(Text(verbatim: hex))
                        .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }
                .padding(.vertical, 6)
            }
        }
        .navigationTitle(t("guidance.vehicle.modes.\(mode.rawValue)"))
        .navigationBarTitleDisplayMode(.inline)
    }

    private func set(indicator: VehicleIndicator? = nil, color: String? = nil) {
        settings.guidance.vehicle = VehicleIndicators.withVehicle(settings.guidance.vehicle, mode: mode, indicator: indicator, color: color)
    }
}
