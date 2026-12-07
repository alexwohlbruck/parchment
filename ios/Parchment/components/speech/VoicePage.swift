import AVFoundation
import SwiftUI

/// Settings → Navigation → Voice (`VoicePicker.vue`): Automatic, the device's voices by how natural they sound, the
/// server's voices, and how to get better ones.
struct VoicePage: View {
    @Bindable private var settings = GuidanceSettingsStore.shared
    @State private var installed = DeviceVoices.installed()
    @State private var online: [SpeechVoice] = []
    @State private var showingSteps = false
    @Environment(\.scenePhase) private var scenePhase

    private var language: String { AppLanguage.current.rawValue }
    private var deviceChoice: String? { settings.deviceVoices[language] }
    private var cloudChoice: String? { settings.speech.voice(for: language) }
    private var automatic: DeviceVoice? { VoiceSelection.automatic(installed, language: language) }

    var body: some View {
        Form {
            Section {
                VoiceRow(name: t("guidance.settings.speechAutomatic"), caption: automaticCaption,
                         selected: deviceChoice == nil && cloudChoice == nil) {
                    settings.setVoice(language)
                } listen: {
                    GuidanceVoiceController.shared.preview(sample, source: VoiceSelection.source(installed, language: language, deviceChoice: nil, cloudChoice: nil))
                }
            }
            Section {
                Button { showingSteps = true } label: {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("guidance.settings.voice.getMore")
                            Text("guidance.settings.voice.getMoreDescription")
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "arrow.down.circle")
                    }
                }
            }
            ForEach(VoiceSelection.groups(installed, language: language), id: \.quality) { group in
                Section(LocalizedStringKey(String("guidance.settings.voice.qualities.\(group.quality.key)"))) {
                    ForEach(group.voices) { voice in
                        VoiceRow(name: voice.name, caption: region(voice.language), selected: deviceChoice == voice.id) {
                            settings.setVoice(language, device: voice.id)
                        } listen: {
                            GuidanceVoiceController.shared.preview(sample, source: .device(voice.id))
                        }
                    }
                }
            }
            if !online.isEmpty {
                Section {
                    ForEach(online.sorted { $0.name < $1.name }) { voice in
                        VoiceRow(name: voice.name, caption: caption(voice), selected: deviceChoice == nil && cloudChoice == voice.id) {
                            settings.setVoice(language, cloud: voice.id)
                        } listen: {
                            GuidanceVoiceController.shared.preview(sample, source: .cloud(voice.id))
                        }
                    }
                } header: {
                    Text("guidance.settings.voice.online")
                } footer: {
                    Text("guidance.settings.voice.onlineCaption")
                }
            }
        }
        .navigationTitle("guidance.settings.speechVoice")
        .navigationBarTitleDisplayMode(.inline)
        .alert("guidance.settings.voice.getMore", isPresented: $showingSteps) {
            Button("general.done", role: .cancel) {}
        } message: {
            Text(verbatim: t("guidance.settings.voice.getMoreSteps", ["language": languageName]))
        }
        .task { online = await SpeechCatalogService.shared.voices(language: language) }
        .onReceive(NotificationCenter.default.publisher(for: AVSpeechSynthesizer.availableVoicesDidChangeNotification)) { _ in
            installed = DeviceVoices.installed()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { installed = DeviceVoices.installed() }
        }
    }

    private var sample: String { t("guidance.settings.speechSample") }

    private var automaticCaption: String {
        automatic.map { t("guidance.settings.voice.automaticUses", ["voice": $0.name]) } ?? t("guidance.settings.voice.automaticOnline")
    }

    private var languageName: String {
        Locale.current.localizedString(forLanguageCode: language) ?? language
    }

    private func region(_ language: String) -> String? {
        Locale(identifier: language).region.flatMap { Locale.current.localizedString(forRegionCode: $0.identifier) }
    }

    /// "United States · Female": the voice's region and, when known, its gender.
    private func caption(_ voice: SpeechVoice) -> String? {
        let gender = voice.gender.flatMap { ["female", "male"].contains($0) ? t("guidance.settings.voice.genders.\($0)") : nil }
        let parts = [region(voice.language), gender].compactMap(\.self)
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}

/// A voice to pick, with a button to hear it first.
private struct VoiceRow: View {
    let name: String
    let caption: String?
    let selected: Bool
    let select: () -> Void
    let listen: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Button(action: listen) {
                Image(systemName: "play.circle.fill")
                    .font(.title2)
                    .symbolRenderingMode(.hierarchical)
            }
            .buttonStyle(.borderless)
            .accessibilityLabel(Text("guidance.settings.speechPreview"))
            Button(action: select) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: name)
                        if let caption {
                            Text(verbatim: caption)
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    }
                    Spacer(minLength: 8)
                    if selected {
                        Image(systemName: "checkmark")
                            .fontWeight(.semibold)
                            .foregroundStyle(.tint)
                    }
                }
                .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(selected ? .isSelected : [])
        }
        .frame(minHeight: 44)
    }
}

private extension VoiceQuality {
    var key: String {
        switch self {
        case .mostNatural: "mostNatural"
        case .natural: "natural"
        case .basic: "basic"
        }
    }
}
