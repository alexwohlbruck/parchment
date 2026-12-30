import Testing
@testable import Parchment
import ParchmentKit

private func voice(_ id: String, _ language: String, _ quality: VoiceQuality, name: String? = nil, systemDefault: Bool = false) -> DeviceVoice {
    DeviceVoice(id: id, name: name ?? id, language: language, quality: quality, isSystemDefault: systemDefault)
}

private let heart = NeuralVoice(id: "af_heart", name: "Heart", language: "en-US")
private let emma = NeuralVoice(id: "bf_emma", name: "Emma", language: "en-GB")
private let dora = NeuralVoice(id: "ef_dora", name: "Dora", language: "es-ES")

struct VoiceSelectionTests {
    private let installed = [
        voice("samantha", "en-US", .basic),
        voice("daniel", "en-GB", .natural),
        voice("evan", "en-US", .natural),
        voice("ava", "en-US", .mostNatural),
        voice("monica", "es-ES", .basic),
    ]

    @Test func automaticPrefersNeuralThenPremiumThenTheServer() {
        #expect(VoiceSelection.automatic(installed, neural: [heart], language: "en-US") == .neural("af_heart"))
        #expect(VoiceSelection.automatic(installed, neural: [], language: "en-US") == .device("ava"))
        let withoutPremium = installed.filter { $0.id != "ava" }
        #expect(VoiceSelection.automatic(withoutPremium, neural: [], language: "en-US") == .cloud(nil))
        #expect(VoiceSelection.automatic(installed, neural: [heart], language: "es-ES") == .cloud(nil))
    }

    @Test func neuralVoicesPreferTheExactRegion() {
        #expect(VoiceSelection.ranked([heart, emma, dora], language: "en-GB") == [emma, heart])
        #expect(VoiceSelection.automatic([], neural: [heart, emma], language: "en-GB") == .neural("bf_emma"))
    }

    @Test func theFallbackIsTheBestSystemVoiceNeverARetroOne() {
        let simulator = [
            voice("com.apple.speech.synthesis.voice.Fred", "en-US", .basic, name: "Fred"),
            voice("com.apple.eloquence.en-US.Eddy", "en-US", .basic, name: "Eddy"),
            voice("com.apple.voice.compact.en-US.Samantha", "en-US", .basic, name: "Samantha", systemDefault: true),
            voice("com.apple.voice.compact.en-US.Aaron", "en-US", .basic, name: "Aaron"),
        ]
        #expect(VoiceSelection.fallback(simulator, language: "en-US")?.name == "Samantha")
        #expect(VoiceSelection.fallback(simulator + [voice("evan", "en-US", .natural)], language: "en-US")?.id == "evan")
        #expect(VoiceSelection.ranked(simulator, language: "en-US").map(\.name) == ["Samantha", "Aaron"])
    }

    @Test func aPickedVoiceWinsWhileItIsInstalled() {
        #expect(VoiceSelection.source(installed, language: "en-US", deviceChoice: "samantha", cloudChoice: nil) == .device("samantha"))
        #expect(VoiceSelection.source(installed, language: "en-US", deviceChoice: "deleted", cloudChoice: nil) == .device("ava"))
        #expect(VoiceSelection.source(installed, language: "en-US", deviceChoice: nil, cloudChoice: "af_heart") == .cloud("af_heart"))
        #expect(VoiceSelection.source(installed, neural: [heart], language: "en-US", deviceChoice: "samantha", cloudChoice: nil) == .device("samantha"))
    }

    @Test func aPickedNeuralVoiceNeedsItsModel() {
        #expect(VoiceSelection.source(installed, neural: [heart], language: "en-US", deviceChoice: "af_heart", cloudChoice: nil) == .neural("af_heart"))
        #expect(VoiceSelection.source(installed, neural: [], language: "en-US", deviceChoice: "af_heart", cloudChoice: nil) == .device("ava"))
    }

    @Test func languagesMatchOnTheirBaseAndEitherSeparator() {
        let ranked = VoiceSelection.ranked([voice("a", "en_AU", .natural), voice("b", "fr-FR", .mostNatural)], language: "en-US")
        #expect(ranked.map(\.id) == ["a"])
    }

    @Test func groupsListTheMostNaturalFirstAndSkipEmptyOnes() {
        let groups = VoiceSelection.groups(installed, language: "en-US")
        #expect(groups.map(\.quality) == [.mostNatural, .natural, .basic])
        #expect(groups[1].voices.map(\.id) == ["evan", "daniel"])
        #expect(VoiceSelection.groups(installed, language: "es-ES").map(\.quality) == [.basic])
    }

    @Test func synthesizerRateFollowsTheMeasuredScale() {
        #expect(SpeechRate.synthesizerRate(1) == 0.5)
        #expect(SpeechRate.synthesizerRate(0.75) == 0.29)
        #expect(abs(SpeechRate.synthesizerRate(1.15) - 0.525) < 0.001)
        #expect(SpeechRate.synthesizerRate(3) == 0.6)
        #expect(SpeechRate.synthesizerRate(.nan) == 0.5)
    }
}
