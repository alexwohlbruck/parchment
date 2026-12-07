import AVFoundation
import UIKit

/// Spoken prompts (`speech.service.ts`, `speech-player.service.ts`): the server's voice first, the device's voice when
/// it misses its deadline or fails, through the voice-prompt audio session held only around each prompt so other
/// audio ducks and comes back. At most three wait; a prompt past its age is dropped.
@MainActor
final class SpeechService: NSObject, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate {
    static let shared = SpeechService()

    private struct Queued {
        var utterance: Utterance
        var queuedAt: Date
    }

    private let api: ApiClient
    private let synthesizer = AVSpeechSynthesizer()
    private var queue: [Queued] = []
    private var player: AVAudioPlayer?
    private var speaking = false
    private var interrupted = false
    private var finish: CheckedContinuation<Void, Never>?

    static let maxQueue = 3
    static let urgentDeadline: TimeInterval = 1.5
    static let deadline: TimeInterval = 3
    static let deviceGiveUp: TimeInterval = 20

    init(api: ApiClient = .shared) {
        self.api = api
        super.init()
        synthesizer.delegate = self
        synthesizer.usesApplicationAudioSession = true
        NotificationCenter.default.addObserver(self, selector: #selector(interruption(_:)),
                                               name: AVAudioSession.interruptionNotification, object: nil)
    }

    var voice: String?

    func speak(_ utterance: Utterance) {
        if utterance.urgent {
            queue.removeAll()
            stopCurrent()
            if UIApplication.shared.applicationState == .active { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
        }
        queue.append(Queued(utterance: utterance, queuedAt: .now))
        if queue.count > Self.maxQueue { queue.removeFirst(queue.count - Self.maxQueue) }
        if !speaking { Task { await drain() } }
    }

    /// Stops and forgets everything, as ending guidance does.
    func stop() {
        queue.removeAll()
        stopCurrent()
    }

    private func stopCurrent() {
        player?.stop()
        player = nil
        if synthesizer.isSpeaking { synthesizer.stopSpeaking(at: .immediate) }
        resumeFinish()
    }

    private func drain() async {
        speaking = true
        defer {
            speaking = false
            deactivate()
        }
        while !queue.isEmpty {
            let next = queue.removeFirst()
            guard Date.now.timeIntervalSince(next.queuedAt) <= next.utterance.maxAgeSec, !interrupted else { continue }
            activate()
            await play(next.utterance)
        }
    }

    private func play(_ utterance: Utterance) async {
        let language = AppLanguage.current.rawValue
        if let audio = await serverAudio(utterance, language: language), let player = try? AVAudioPlayer(data: audio) {
            self.player = player
            player.delegate = self
            await withCheckedContinuation { continuation in
                finish = continuation
                if !player.play() { resumeFinish() }
            }
            return
        }
        let spoken = AVSpeechUtterance(string: utterance.text)
        spoken.voice = AVSpeechSynthesisVoice(language: language)
        spoken.rate = Float(Double(AVSpeechUtteranceDefaultSpeechRate) * utterance.rate)
        await withCheckedContinuation { continuation in
            finish = continuation
            synthesizer.speak(spoken)
            Task { [weak self] in
                try? await Task.sleep(for: .seconds(Self.deviceGiveUp))
                self?.resumeFinish()
            }
        }
    }

    /// The server's audio, or nil when it misses the deadline or fails.
    private func serverAudio(_ utterance: Utterance, language: String) async -> Data? {
        let body = Body(text: utterance.text, language: language, voice: voice, rate: utterance.rate)
        let deadline = utterance.urgent ? Self.urgentDeadline : Self.deadline
        return await withTaskGroup(of: Data?.self) { group in
            group.addTask { [api] in
                guard let response = try? await api.post("/speech", body: body), (200..<300).contains(response.status) else { return nil }
                return response.data
            }
            group.addTask {
                try? await Task.sleep(for: .seconds(deadline))
                return nil
            }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first
        }
    }

    private nonisolated struct Body: Encodable, Sendable {
        var text: String
        var language: String
        var voice: String?
        var rate: Double
    }

    private func activate() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .voicePrompt, options: [.duckOthers, .interruptSpokenAudioAndMixWithOthers])
        try? session.setActive(true)
    }

    private func deactivate() {
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private func resumeFinish() {
        let continuation = finish
        finish = nil
        continuation?.resume()
    }

    @objc private func interruption(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw)
        else { return }
        interrupted = type == .began
        if interrupted { stopCurrent() }
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        Task { @MainActor in self.resumeFinish() }
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        Task { @MainActor in self.resumeFinish() }
    }

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor in self.resumeFinish() }
    }
}
