import Testing
@testable import Parchment

private func voice(_ id: String, _ language: String, _ quality: VoiceQuality, name: String? = nil) -> DeviceVoice {
    DeviceVoice(id: id, name: name ?? id, language: language, quality: quality)
}

struct VoiceSelectionTests {
    private let installed = [
        voice("samantha", "en-US", .basic),
        voice("daniel", "en-GB", .natural),
        voice("evan", "en-US", .natural),
        voice("ava", "en-US", .mostNatural),
        voice("monica", "es-ES", .basic),
    ]

    @Test func automaticPrefersTheMostNaturalVoiceThenTheExactRegion() {
        #expect(VoiceSelection.automatic(installed, language: "en-US")?.id == "ava")
        let withoutPremium = installed.filter { $0.id != "ava" }
        #expect(VoiceSelection.automatic(withoutPremium, language: "en-US")?.id == "evan")
        #expect(VoiceSelection.automatic(withoutPremium, language: "en-GB")?.id == "daniel")
    }

    @Test func automaticIgnoresBasicVoices() {
        #expect(VoiceSelection.automatic(installed, language: "es-ES") == nil)
    }

    @Test func onlyBasicDeviceVoicesFallBackToTheServerVoice() {
        #expect(VoiceSelection.source(installed, language: "es-ES", deviceChoice: nil, cloudChoice: nil) == .cloud(nil))
        #expect(VoiceSelection.source(installed, language: "en-US", deviceChoice: nil, cloudChoice: nil) == .device("ava"))
    }

    @Test func aPickedVoiceWinsWhileItIsInstalled() {
        #expect(VoiceSelection.source(installed, language: "en-US", deviceChoice: "samantha", cloudChoice: nil) == .device("samantha"))
        #expect(VoiceSelection.source(installed, language: "en-US", deviceChoice: "deleted", cloudChoice: nil) == .device("ava"))
        #expect(VoiceSelection.source(installed, language: "en-US", deviceChoice: nil, cloudChoice: "af_heart") == .cloud("af_heart"))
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
