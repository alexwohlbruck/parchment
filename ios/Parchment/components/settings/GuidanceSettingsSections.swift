import SwiftUI

/// Settings → Navigation's Turn-by-turn and Voice sections (`GuidanceSettingsSection.vue`, `SpeechSettings.vue`).
struct GuidanceSettingsSections: View {
    @Bindable private var settings = GuidanceSettingsStore.shared
    @State private var voices: [SpeechVoice] = []

    private static let rates = [0.75, 1, 1.15, 1.25, 1.5]
    private var language: String { AppLanguage.current.rawValue }

    var body: some View {
        SettingsSection("guidance.settings.title", id: "turn-by-turn") {
            Picker(selection: $settings.guidance.cameraMode) {
                ForEach(CameraMode.cycle, id: \.self) { Text(LocalizedStringKey(String("guidance.camera.modes.\($0.rawValue)"))).tag($0) }
            } label: {
                SettingsItem(title: "guidance.settings.cameraMode", systemImage: "view.3d")
            }
            Picker(selection: $settings.guidance.bearingMode) {
                ForEach([BearingMode.lookAhead, .straight], id: \.self) {
                    Text(LocalizedStringKey(String("guidance.camera.bearing.\($0.rawValue)"))).tag($0)
                }
            } label: {
                SettingsItem(title: "guidance.settings.bearingMode", systemImage: "safari")
            }
            Picker(selection: $settings.guidance.speedDisplay) {
                ForEach(SpeedDisplay.allCases, id: \.self) { Text(LocalizedStringKey(String("guidance.speed.displays.\($0.rawValue)"))).tag($0) }
            } label: {
                SettingsItem(title: "guidance.settings.speedDisplay", description: "guidance.settings.speedDisplayDescription",
                             systemImage: "gauge.with.needle")
            }
        }

        SettingsSection("guidance.vehicle.title", id: "location-marker") {
            ForEach([PuckMode.driving, .cycling], id: \.self) { mode in
                Picker(selection: indicator(mode)) {
                    ForEach(VehicleIndicators.indicators[mode] ?? [], id: \.self) {
                        Text(LocalizedStringKey(String("guidance.vehicle.indicators.\($0.rawValue)"))).tag($0)
                    }
                } label: {
                    SettingsItem(title: LocalizedStringKey(String("guidance.vehicle.modes.\(mode.rawValue)")),
                                 systemImage: mode == .driving ? "car.fill" : "bicycle")
                }
            }
            VehicleColorRow(selection: vehicleColor)
        } footer: {
            Text("guidance.vehicle.description")
        }

        SettingsSection("guidance.settings.voiceTitle", id: "voice") {
            Picker(selection: Binding(get: { settings.speech.voices[language] ?? "" }, set: { settings.speech.voices[language] = $0 })) {
                Text("guidance.settings.speechAutomatic").tag("")
                ForEach(voices) { Text(verbatim: $0.name).tag($0.id) }
            } label: {
                SettingsItem(title: "guidance.settings.speechVoice",
                             description: voices.isEmpty ? "guidance.settings.speechFallbackDevice" : "guidance.settings.speechVoiceDescription",
                             systemImage: "speaker.wave.2")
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
            Button("guidance.settings.speechPreview", systemImage: "play.circle") {
                GuidanceVoiceController.shared.preview(t("guidance.settings.speechSample"))
            }
        }
        .task { voices = await SpeechCatalogService.shared.voices(language: language) }
    }

    private func indicator(_ mode: PuckMode) -> Binding<VehicleIndicator> {
        Binding(get: { VehicleIndicators.choice(settings.guidance.vehicle, travelMode: mode.rawValue).indicator },
                set: { settings.guidance.vehicle = VehicleIndicators.withVehicle(settings.guidance.vehicle, mode: mode, indicator: $0) })
    }

    /// One colour for every mode's marker.
    private var vehicleColor: Binding<String> {
        Binding(get: { VehicleIndicators.choice(settings.guidance.vehicle, travelMode: PuckMode.driving.rawValue).color },
                set: { color in
                    settings.guidance.vehicle = VehicleIndicators.puckModes.reduce(settings.guidance.vehicle) {
                        VehicleIndicators.withVehicle($0, mode: $1, color: color)
                    }
                })
    }
}

/// The marker colours as a row of swatches, the chosen one ringed.
private struct VehicleColorRow: View {
    @Binding var selection: String

    var body: some View {
        HStack {
            SettingsItem(title: "guidance.vehicle.color", systemImage: "paintpalette")
            Spacer(minLength: 8)
            HStack(spacing: 5) {
                ForEach(VehicleIndicators.colors, id: \.self) { hex in
                    let color = CSSColor(hex) ?? CSSColor(red: 0, green: 0, blue: 0)
                    Button { selection = hex } label: {
                        Circle()
                            .fill(Color(red: color.red, green: color.green, blue: color.blue))
                            .overlay(Circle().strokeBorder(.primary.opacity(0.15), lineWidth: 1))
                            .padding(selection == hex ? 3 : 0)
                            .overlay(Circle().strokeBorder(selection == hex ? Color.primary : .clear, lineWidth: 2))
                            .frame(width: 24, height: 24)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text(verbatim: hex))
                    .accessibilityAddTraits(selection == hex ? .isSelected : [])
                }
            }
        }
        .frame(minHeight: 44)
    }
}
