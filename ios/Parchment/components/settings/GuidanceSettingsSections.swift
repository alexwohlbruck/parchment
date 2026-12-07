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
}
