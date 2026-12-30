import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

private typealias F = GuidanceFixtures

private func en(_ key: String, _ args: [String: Any]) -> String { GuidanceTranslator.en(key, args) }

struct SpeechDeliveryTests {
    private static func step(_ at: Double) -> NavStep {
        NavStep(index: 0, segmentIndex: 0, startDistance: at, instruction: NavInstruction(type: "turn", coordinate: F.origin))
    }

    private static func maneuver(_ phase: AnnouncementPhase, _ at: Double) -> Announcement {
        .maneuver(ManeuverPrompt(phase: phase, step: step(at), distance: 0))
    }

    private let steps = [step(0), step(300), step(900)]

    @Test func speaksEverythingOnAllAndNothingOnSilent() {
        #expect(SpeechDelivery.isSpoken(.all, Self.maneuver(.now, 0)))
        #expect(!SpeechDelivery.isSpoken(.silent, .reroute))
    }

    @Test func speaksOnlyAlertsOnAlerts() {
        #expect(!SpeechDelivery.isSpoken(.alerts, Self.maneuver(.now, 0)))
        #expect(SpeechDelivery.isSpoken(.alerts, .reroute))
        #expect(!SpeechDelivery.isSpoken(.alerts, .stationStep(text: "Take the stairs")))
    }

    @Test func screenReaderReadsOnlyWhatTheVoiceKeepsQuiet() {
        #expect(SpeechDelivery.isAnnounced(.silent, Self.maneuver(.now, 0), screenReader: true))
        #expect(SpeechDelivery.isAnnounced(.alerts, Self.maneuver(.now, 0), screenReader: true))
        #expect(!SpeechDelivery.isAnnounced(.alerts, .reroute, screenReader: true))
        #expect(!SpeechDelivery.isAnnounced(.all, Self.maneuver(.now, 0), screenReader: true))
        #expect(!SpeechDelivery.isAnnounced(.silent, Self.maneuver(.now, 0), screenReader: false))
    }

    @Test func isUrgentOnlyForATurnHappeningNow() {
        #expect(SpeechDelivery.isUrgent(Self.maneuver(.now, 0)))
        #expect(!SpeechDelivery.isUrgent(Self.maneuver(.approach, 0)))
        #expect(!SpeechDelivery.isUrgent(.reroute))
    }

    @Test func givesAnEarlyPromptUntilItsOwnTurn() {
        #expect(SpeechDelivery.windowSec(Self.maneuver(.approach, 300), steps: steps, s: 100, speed: 10, adaptive: true) == 20)
    }

    @Test func givesANowPromptUntilTheStepAfterItsTurn() {
        #expect(SpeechDelivery.windowSec(Self.maneuver(.now, 300), steps: steps, s: 290, speed: 10, adaptive: true) == 61)
    }

    @Test func givesOtherSpeechUntilTheNextStepAhead() throws {
        #expect(SpeechDelivery.windowSec(.reroute, steps: steps, s: 100, speed: 10, adaptive: true) == 20)
        #expect(abs(try #require(SpeechDelivery.windowSec(.reroute, steps: steps, s: 299.5, speed: 10, adaptive: true)) - 60.05) < 0.005)
    }

    @Test func isUnknownWhenAdaptiveIsOffTheTravellerIsSlowOrNoStepIsAhead() {
        #expect(SpeechDelivery.windowSec(.reroute, steps: steps, s: 100, speed: 10, adaptive: false) == nil)
        #expect(SpeechDelivery.windowSec(.reroute, steps: steps, s: 100, speed: 0.5, adaptive: true) == nil)
        #expect(SpeechDelivery.windowSec(.reroute, steps: steps, s: 950, speed: 10, adaptive: true) == nil)
    }

    private let long = "In two hundred feet turn right then immediately keep left"

    @Test func keepsThePreferredRateAndAtLeast8SecondsOfQueueLifeWithNoWindow() {
        let delivery = SpeechDelivery.delivery("Turn left", baseRate: 1.15)
        #expect(delivery.rate == 1.15 && delivery.maxAgeSec == 8)
    }

    @Test func capsQueueLifeAt30SecondsForVeryLongSpeech() {
        let text = Array(repeating: "word", count: 200).joined(separator: " ")
        #expect(SpeechDelivery.delivery(text, baseRate: 1).maxAgeSec == 30)
    }

    @Test func speedsUpAndExpiresSoonerWhenTheWindowIsShort() {
        let delivery = SpeechDelivery.delivery(long, baseRate: 1, availableSec: 2)
        #expect(delivery.rate == 1.5 && delivery.maxAgeSec == 2)
    }

    @Test func neverExpiresInUnderHalfASecond() {
        #expect(SpeechDelivery.delivery(long, baseRate: 1, availableSec: 0.1).maxAgeSec == 0.5)
        #expect(SpeechDelivery.delivery(long, baseRate: 1, availableSec: -3).maxAgeSec == 0.5)
    }

    @Test func treatsAZeroWindowAsNoWindow() {
        #expect(SpeechDelivery.delivery("Turn left", baseRate: 1, availableSec: 0).maxAgeSec == 8)
    }

    @Test func plansAnUtteranceByTheTravelModesSound() throws {
        let turn = Self.maneuver(.now, 300)
        let speak = { (mode: String) in
            SpeechDelivery.utterance(turn, text: "Turn left", travelMode: mode, steps: steps, s: 290, speed: 10,
                                     preferences: .defaults, speech: SpeechPreferences(rate: 1.2))
        }
        #expect(speak("walking") == nil)
        let utterance = try #require(speak("biking"))
        #expect(utterance == Utterance(text: "Turn left", rate: 1.2, maxAgeSec: 8, urgent: true, isAlert: false))
    }
}

struct GuidancePreferencesTests {
    @Test func soundCyclesAllAlertsSilentAndBack() {
        #expect(SoundMode.all.next == .alerts)
        #expect(SoundMode.alerts.next == .silent)
        #expect(SoundMode.silent.next == .all)
    }

    @Test func fillsKeysAddedSinceTheAccountLastSaved() {
        let prefs = GuidancePreferences.merge(.object(["cameraMode": .string("north-up")]))
        #expect(prefs.cameraMode == .northUp)
        #expect(prefs.adaptiveSpeech)
        #expect(GuidancePreferences.merge(.string("nope")) == .defaults)
    }

    @Test func keepsStoredKeysItDoesNotReadWhenSaved() {
        let future = JSONValue.object(["enabled": .bool(true)])
        let prefs = GuidancePreferences.merge(.object(["futureKey": future, "adaptiveSpeech": .bool(false)]))
        #expect(!prefs.adaptiveSpeech)
        #expect(prefs.json["futureKey"] == future)
        #expect(GuidancePreferences.merge(prefs.json) == prefs)
    }

    @Test func readsEachModesVehicleFillingTheRestWithDefaults() {
        let vehicle = JSONValue.object(["driving": .object(["indicator": .string("suv")]), "cycling": .object(["color": .string("#e5383b")])])
        let prefs = GuidancePreferences.merge(.object(["vehicle": vehicle]))
        #expect(prefs.vehicle[.driving] == VehicleChoice(indicator: .suv, color: VehicleIndicators.defaultColor))
        #expect(prefs.vehicle[.cycling] == VehicleChoice(indicator: .arrow, color: "#e5383b"))
        #expect(prefs.vehicle[.walking] == VehicleIndicators.defaultPreferences[.walking])
        #expect(GuidancePreferences.merge(prefs.json) == prefs)
    }

    @Test func soundDefaultsByModeAndStoresBikingAsCycling() {
        var prefs = GuidancePreferences.defaults
        #expect(prefs.soundMode(for: "driving") == .all)
        #expect(prefs.soundMode(for: "biking") == .all)
        #expect(prefs.soundMode(for: "walking") == .alerts)
        #expect(prefs.soundMode(for: "transit") == .all)
        prefs.cycleSoundMode(for: "biking")
        #expect(prefs.sound["cycling"] == .alerts)
        #expect(prefs.sound["biking"] == nil)
        let stored = GuidancePreferences.merge(.object(["sound": .object(["biking": .string("silent"), "driving": .string("alerts")])]))
        #expect(stored.soundMode(for: "cycling") == .silent)
        #expect(stored.soundMode(for: "walking") == .alerts)
    }

    @Test func speechDefaultsToTheNormalRateAndAutomaticVoices() {
        #expect(SpeechPreferences.merge(nil) == SpeechPreferences(rate: 1, voices: [:]))
        let prefs = SpeechPreferences.merge(.object(["rate": .number(1.25), "voices": .object(["en-US": .string("ava"), "es-ES": .string("")])]))
        #expect(prefs.rate == 1.25)
        #expect(prefs.voice(for: "en-US") == "ava")
        #expect(prefs.voice(for: "es-ES") == nil)
    }
}

struct RoadNumbersTests {
    @Test func readsInterstatesDigitByPair() {
        #expect(RoadNumbers.spoken("Take the exit onto I-485 South", language: "en-US") == "Take the exit onto I 4 85 South")
        #expect(RoadNumbers.spoken("Merge onto I 77", language: "en-US") == "Merge onto I 77")
        #expect(RoadNumbers.spoken("Keep left onto I-405", language: "en-US") == "Keep left onto I 4 oh 5")
    }

    @Test func spellsUSAndStateRoutePrefixes() {
        #expect(RoadNumbers.spoken("Turn right onto US-74", language: "en-US") == "Turn right onto U S 74")
        #expect(RoadNumbers.spoken("Continue on NC 160", language: "en-US") == "Continue on N C 1 60")
    }

    @Test func saysZeroInSpanish() {
        #expect(RoadNumbers.spoken("Incorpórate a la I-405", language: "es-ES") == "Incorpórate a la I 4 cero 5")
    }

    @Test func leavesOtherWordsAndNumbersAlone() {
        #expect(RoadNumbers.spoken("In 500 feet, turn left onto NE 45th Street", language: "en-US") == "In 500 feet, turn left onto NE 45th Street")
        #expect(RoadNumbers.spoken("Take exit 12B toward XY 300", language: "en-US") == "Take exit 12B toward XY 300")
        #expect(RoadNumbers.spokenNumber("1010", zero: "oh") == "10 10")
        #expect(RoadNumbers.spokenNumber("2005", zero: "oh") == "20 oh 5")
    }
}
