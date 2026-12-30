import AVFoundation
import ParchmentKit
import SwiftUI

/// Settings → Navigation → Voice (`VoicePicker.vue`): Automatic, the app's natural voices and the device's by how
/// natural they sound, the server's voices, and how to get better ones.
struct VoicePage: View {
    @Bindable private var settings = GuidanceSettingsStore.shared
    private var neural = NeuralVoiceStore.shared
    @State private var installed = DeviceVoices.installed()
    @State private var online: [SpeechVoice] = []
    @State private var showingSteps = false
    @State private var regionFilter: String?
    @State private var genderFilter: String?
    @Environment(\.scenePhase) private var scenePhase

    private var language: String { AppLanguage.current.rawValue }
    private var deviceChoice: String? { settings.deviceVoices[language] }
    private var cloudChoice: String? { settings.speech.voice(for: language) }
    private var neuralVoices: [NeuralVoice] {
        VoiceSelection.ranked(neural.voices, language: language).filter { shows($0.language, gender: $0.gender) }
    }
    private var groups: [(quality: VoiceQuality, voices: [DeviceVoice])] {
        VoiceSelection.groups(installed, language: language).compactMap { group in
            let voices = group.voices.filter { shows($0.language, gender: nil) }
            return voices.isEmpty ? nil : (group.quality, voices)
        }
    }
    private var onlineVoices: [SpeechVoice] { online.filter { shows($0.language, gender: $0.gender) }.sorted { $0.name < $1.name } }
    private var base: String { VoiceFilters.baseLanguage(language) }
    private var regions: [String] {
        VoiceFilters.regions(neural.voices.map(\.language) + installed.map(\.language) + online.map(\.language), language: base)
    }
    private var genders: [String] {
        VoiceFilters.genders(neural.voices.filter { VoiceFilters.baseLanguage($0.language) == base }.map(\.gender) + online.map(\.gender))
    }
    private var filtering: Bool { regionFilter != nil || genderFilter != nil }
    private var nothingMatches: Bool { filtering && neuralVoices.isEmpty && groups.isEmpty && onlineVoices.isEmpty }

    private func shows(_ tag: String, gender: String?) -> Bool {
        VoiceFilters.matches(language: tag, gender: gender, region: regionFilter, wantedGender: genderFilter)
    }
    private var premium: [DeviceVoice] { groups.first { $0.quality == .mostNatural }?.voices ?? [] }

    var body: some View {
        GroupedForm {
            Section {
                VoiceRow(name: t("guidance.settings.speechAutomatic"), caption: automaticCaption,
                         selected: deviceChoice == nil && cloudChoice == nil) {
                    settings.setVoice(language)
                } listen: {
                    GuidanceVoiceController.shared.preview(sample, source: VoiceSelection.source(installed, language: language, deviceChoice: nil, cloudChoice: nil))
                }
            } footer: {
                Text("guidance.settings.voice.pickerDescription")
            }
            if regions.count > 1 || genders.count > 1 {
                Section {
                    HStack(spacing: 8) {
                        if regions.count > 1 {
                            Picker("guidance.settings.voice.allRegions", selection: $regionFilter) {
                                Text("guidance.settings.voice.allRegions").tag(String?.none)
                                ForEach(regions, id: \.self) { code in
                                    Text(verbatim: Locale.current.localizedString(forRegionCode: code) ?? code).tag(Optional(code))
                                }
                            }
                        }
                        if genders.count > 1 {
                            Picker("guidance.settings.voice.anyGender", selection: $genderFilter) {
                                Text("guidance.settings.voice.anyGender").tag(String?.none)
                                ForEach(genders, id: \.self) { Text(verbatim: t("guidance.settings.voice.genders.\($0)")).tag(Optional($0)) }
                            }
                        }
                        Spacer(minLength: 0)
                    }
                    .pickerStyle(.menu)
                    .labelsHidden()
                    if nothingMatches {
                        Text("guidance.settings.voice.noMatches").foregroundStyle(.secondary)
                    }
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
            if !(filtering && neuralVoices.isEmpty && premium.isEmpty) {
            Section("guidance.settings.voice.qualities.mostNatural") {
                if neural.state == .ready {
                    ForEach(neuralVoices) { voice in
                        VoiceRow(name: voice.name, caption: caption(voice.language, gender: voice.gender), selected: deviceChoice == voice.id) {
                            settings.setVoice(language, device: voice.id)
                        } listen: {
                            GuidanceVoiceController.shared.preview(sample, source: .neural(voice.id))
                        }
                    }
                } else {
                    NeuralDownloadRow(state: neural.state) { neural.install(overCellular: true) }
                }
                ForEach(premium) { voice in deviceRow(voice) }
            }
            }
            ForEach(groups.filter { $0.quality != .mostNatural }, id: \.quality) { group in
                Section(t("guidance.settings.voice.qualities.\(group.quality.key)")) {
                    ForEach(group.voices) { voice in deviceRow(voice) }
                }
            }
            if !onlineVoices.isEmpty {
                Section {
                    ForEach(onlineVoices) { voice in
                        VoiceRow(name: voice.name, caption: caption(voice.language, gender: voice.gender),
                                 selected: deviceChoice == nil && cloudChoice == voice.id) {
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
        .task {
            neural.install()
            online = await SpeechCatalogService.shared.voices(language: language)
        }
        .onReceive(NotificationCenter.default.publisher(for: AVSpeechSynthesizer.availableVoicesDidChangeNotification)) { _ in
            installed = DeviceVoices.installed()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { installed = DeviceVoices.installed() }
        }
    }

    private var sample: String { t("guidance.settings.speechSample") }

    private func deviceRow(_ voice: DeviceVoice) -> some View {
        VoiceRow(name: voice.name, caption: region(voice.language), selected: deviceChoice == voice.id) {
            settings.setVoice(language, device: voice.id)
        } listen: {
            GuidanceVoiceController.shared.preview(sample, source: .device(voice.id))
        }
    }

    private var automaticCaption: String {
        let name: String? = switch VoiceSelection.automatic(installed, neural: neural.voices, language: language) {
        case .neural(let id): neural.voices.first { $0.id == id }?.name
        case .device(let id): installed.first { $0.id == id }?.name
        case .cloud: nil
        }
        return name.map { t("guidance.settings.voice.automaticUses", ["voice": $0]) } ?? t("guidance.settings.voice.automaticOnline")
    }

    private var languageName: String {
        Locale.current.localizedString(forLanguageCode: language) ?? language
    }

    private func region(_ language: String) -> String? {
        Locale(identifier: language).region.flatMap { Locale.current.localizedString(forRegionCode: $0.identifier) }
    }

    /// "United States · Female": the voice's region and, when known, its gender.
    private func caption(_ language: String, gender: String?) -> String? {
        let gender = gender.flatMap { ["female", "male"].contains($0) ? t("guidance.settings.voice.genders.\($0)") : nil }
        let parts = [region(language), gender].compactMap(\.self)
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}

/// Fetches the app's natural voices: the size before, a spinner during, and a retry after a failure.
private struct NeuralDownloadRow: View {
    let state: NeuralVoiceStore.State
    let download: () -> Void

    var body: some View {
        Button(action: download) {
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    Text(state == .downloading ? "guidance.settings.voice.neural.downloading" : "guidance.settings.voice.neural.download")
                    Text(verbatim: caption)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            } icon: {
                if state == .downloading { ProgressView() } else { Image(systemName: "arrow.down.circle") }
            }
        }
        .disabled(state == .downloading)
        .frame(minHeight: 44)
    }

    private var caption: String {
        if state == .failed { return t("guidance.settings.voice.neural.failed") }
        let size = ByteCountFormatter.string(fromByteCount: NeuralSpeech.downloadBytes, countStyle: .file)
        return t("guidance.settings.voice.neural.downloadCaption", ["size": size])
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
