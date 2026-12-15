import AVFoundation
import ParchmentKit
import UIKit
import os

/// Spoken prompts (`speech.service.ts`, `speech-player.service.ts`): the app's neural voice, a system voice, or a
/// server voice, with the best system voice covering a missed deadline, through the voice-prompt audio session held only around each prompt so
/// other audio ducks and comes back. At most three wait; a prompt past its age is dropped.
@MainActor
final class SpeechService: NSObject, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate {
    static let shared = SpeechService()

    private struct Queued {
        var utterance: Utterance
        var source: VoiceSource
        var queuedAt: Date
    }

    private let api: ApiClient
    private let neural: NeuralSpeech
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

    init(api: ApiClient = .shared, neural: NeuralSpeech = .shared) {
        self.api = api
        self.neural = neural
        super.init()
        synthesizer.delegate = self
        synthesizer.usesApplicationAudioSession = true
        NotificationCenter.default.addObserver(self, selector: #selector(interruption(_:)),
                                               name: AVAudioSession.interruptionNotification, object: nil)
    }

    var source: VoiceSource = .cloud(nil) {
        didSet { if case .neural = source { Task { [neural] in await neural.warm(language: AppLanguage.current.rawValue) } } }
    }

    /// Renders a prompt that is coming up, so a neural voice plays it without a pause.
    func prepare(_ utterance: Utterance) {
        guard case .neural(let voice) = source else { return }
        Task { [neural] in await neural.prepare(utterance.text, voice: voice, speed: utterance.rate) }
    }

    /// Speaks `utterance` in `source`, or in guidance's voice when nil.
    func speak(_ utterance: Utterance, source: VoiceSource? = nil) {
        if utterance.urgent {
            queue.removeAll()
            stopCurrent()
            if UIApplication.shared.applicationState == .active { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
        }
        queue.append(Queued(utterance: utterance, source: source ?? self.source, queuedAt: .now))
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
            await play(next.utterance, source: next.source)
        }
    }

    private func play(_ utterance: Utterance, source: VoiceSource) async {
        let language = AppLanguage.current.rawValue
        if let audio = await rendered(utterance, source: source, language: language), let player = try? AVAudioPlayer(data: audio) {
            self.player = player
            player.delegate = self
            await withCheckedContinuation { continuation in
                finish = continuation
                if !player.play() { resumeFinish() }
            }
            return
        }
        let spoken = AVSpeechUtterance(string: utterance.text)
        spoken.voice = deviceVoice(source, language: language)
        spoken.rate = SpeechRate.synthesizerRate(utterance.rate)
        await withCheckedContinuation { continuation in
            finish = continuation
            synthesizer.speak(spoken)
            Task { [weak self] in
                try? await Task.sleep(for: .seconds(Self.deviceGiveUp))
                self?.resumeFinish()
            }
        }
    }

    /// The neural or server voice's audio, or nil when it misses the deadline, fails, or the source is a system voice.
    private func rendered(_ utterance: Utterance, source: VoiceSource, language: String) async -> Data? {
        let deadline = utterance.urgent ? Self.urgentDeadline : Self.deadline
        switch source {
        case .neural(let voice):
            return await within(deadline) { [neural] in await neural.audio(utterance.text, voice: voice, speed: utterance.rate) }
        case .cloud(let voice):
            let body = Body(text: utterance.text, language: language, voice: voice, rate: utterance.rate)
            return await within(deadline) { [api] in
                guard let response = try? await api.post("/speech", body: body), (200..<300).contains(response.status) else { return nil }
                return response.data
            }
        case .device:
            return nil
        }
    }

    private func deviceVoice(_ source: VoiceSource, language: String) -> AVSpeechSynthesisVoice? {
        if case .device(let id) = source, let voice = AVSpeechSynthesisVoice(identifier: id) { return voice }
        return VoiceSelection.fallback(DeviceVoices.installed(), language: language)
            .flatMap { AVSpeechSynthesisVoice(identifier: $0.id) } ?? AVSpeechSynthesisVoice(language: language)
    }

    /// `work`'s result, or nil once `seconds` pass; work still running then is cancelled but may finish (and cache).
    private func within(_ seconds: TimeInterval, _ work: @escaping @Sendable () async -> Data?) async -> Data? {
        await withCheckedContinuation { continuation in
            let answered = OSAllocatedUnfairLock(initialState: false)
            let answer: @Sendable (Data?) -> Void = { data in
                if answered.withLock({ done in defer { done = true }; return !done }) { continuation.resume(returning: data) }
            }
            let task = Task { answer(await work()) }
            Task {
                try? await Task.sleep(for: .seconds(seconds))
                task.cancel()
                answer(nil)
            }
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

    // AVAudioSession posts interruptions on its own thread.
    @objc nonisolated private func interruption(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw)
        else { return }
        let began = type == .began
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            interrupted = began
            if began { stopCurrent() }
        }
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
