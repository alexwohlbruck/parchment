import Observation

/// Whether the app's natural voices are on this device, and their download.
@Observable
final class NeuralVoiceStore {
    static let shared = NeuralVoiceStore()

    enum State: Equatable {
        case absent
        case downloading
        case failed
        case ready
    }

    private(set) var state: State = NeuralSpeech.isInstalled ? .ready : .absent

    var voices: [NeuralVoice] { state == .ready ? NeuralSpeech.catalog : [] }

    /// Starts the download, on Wi-Fi only unless the user asked for it.
    func install(overCellular: Bool = false) {
        guard state == .absent || state == .failed else { return }
        Task {
            if !overCellular {
                guard await NeuralSpeech.onUnmeteredNetwork() else { return }
            }
            guard state != .downloading, state != .ready else { return }
            state = .downloading
            do {
                try await NeuralSpeech.shared.install()
                state = .ready
            } catch {
                state = .failed
            }
        }
    }
}
