import AVFoundation
import ParchmentKit

/// Spoken prompts on the watch (31k): navigation prompts that duck other audio, through headphones when connected.
final class GuideVoice {
    private let synthesizer = AVSpeechSynthesizer()

    /// Bluetooth or wired headphones are the current output.
    var hasHeadphones: Bool {
        AVAudioSession.sharedInstance().currentRoute.outputs.contains {
            [.bluetoothA2DP, .bluetoothLE, .bluetoothHFP, .headphones].contains($0.portType)
        }
    }

    func speak(_ text: String, urgent: Bool) {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .voicePrompt, options: [.duckOthers])
        try? session.setActive(true)
        if urgent { synthesizer.stopSpeaking(at: .immediate) }
        let utterance = AVSpeechUtterance(string: text)
        synthesizer.speak(utterance)
    }

    func stop() {
        synthesizer.stopSpeaking(at: .immediate)
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}
