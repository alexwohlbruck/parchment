import Foundation
import Testing
#if canImport(Parchment)
@testable import Parchment
@testable import ParchmentKit
#else
@testable import GuidanceCore
#endif

/// The web's announcements, phrases, speech-delivery, speech-rate, turn-callout and guidance-preferences tests.
private typealias F = GuidanceFixtures

private func en(_ key: String, _ args: [String: Any]) -> String { GuidanceTranslator.en(key, args) }

private func puckAt(_ route: NavRoute, _ s: Double, _ speed: Double) -> PuckState {
    PuckState(position: route.point(at: s), bearing: route.smoothedBearing(at: s, window: 5), s: s, speed: speed, snapped: true,
              stepIndex: route.stepIndex(at: s), estimated: false)
}

/// Drives the whole route at a steady speed, collecting every prompt.
private func drive(_ route: NavRoute, _ speed: Double, step: Double = 2) -> [(s: Double, a: Announcement)] {
    let announcer = Announcer(route, destination: nil)
    var heard: [(s: Double, a: Announcement)] = []
    for s in stride(from: 0, through: route.length, by: step) {
        heard += announcer.update(puckAt(route, s, speed)).map { (s, $0) }
    }
    return heard
}

private func maneuvers(_ announcements: [Announcement]) -> [ManeuverPrompt] {
    announcements.compactMap(\.maneuver)
}

private func startPrompt(_ announcement: Announcement?) -> StartPrompt? {
    if case .start(let start) = announcement { start } else { nil }
}

struct AnnouncementTests {
    private let route = NavRoute([F.cityDrive()])

    @Test func leadDistancesGrowWithSpeedAndNeverDropBelowTheModeFloor() {
        #expect(Announcer.leadDistances(mode: "driving", speed: 30).approach > Announcer.leadDistances(mode: "driving", speed: 10).approach)
        #expect(Announcer.leadDistances(mode: "driving", speed: 0).approach == Announcer.leadDistances(mode: "driving", speed: 13.9).approach)
        #expect(Announcer.leadDistances(mode: "walking", speed: 1.4).prepare == nil)
    }

    @Test func announcesEachTurnOnceApproachBeforeNowThenArrival() {
        let heard = drive(route, 12)
        for index in [1, 2] {
            let phases = heard.compactMap { $0.a.maneuver }.filter { $0.step.index == index }.map(\.phase)
            #expect(Array(phases.suffix(2)) == [.approach, .now])
            #expect(Set(phases.map(\.rawValue)).count == phases.count)
        }
        #expect(heard.filter { if case .arrived = $0.a { true } else { false } }.count == 1)
    }

    @Test func speaksTheTurnNowPromptShortlyBeforeTheTurn() throws {
        let now = try #require(drive(route, 12).first { $0.a.maneuver?.phase == .now && $0.a.maneuver?.step.index == 1 })
        #expect(600 - now.s > 10)
        #expect(600 - now.s < 110)
    }

    @Test func aLongStraightGetsAContinuePrompt() throws {
        let geometry = F.polyline([(0, 6000), (90, 500)])
        let highway = NavRoute([NavSegmentInput(mode: "driving", geometry: geometry, instructions: [
            F.instruction("start", F.polyline([(0, 1)])[0], streetName: "I 85"),
            F.instruction("turn", F.polyline([(0, 6000)]).last!, modifier: "right"),
        ])])
        let heard = drive(highway, 30, step: 5)
        #expect(try #require(heard.first).a.maneuver?.phase == .continue)
        #expect(heard.contains { $0.a.maneuver?.phase == .prepare })
    }

    @Test func aLongBlockOnFootGetsAContinuePrompt() {
        let continues = { (route: NavRoute) in drive(route, 1.4).filter { $0.a.maneuver?.phase == .continue }.count }
        #expect(continues(F.gridWalk([])) == 1)
        let geometry = F.polyline([(0, 300), (90, 300)])
        let short = NavRoute([NavSegmentInput(mode: "walking", geometry: geometry, instructions: [
            F.instruction("start", geometry[0], distance: 300, duration: 210),
            F.instruction("turn", geometry[30], modifier: "right", distance: 300, duration: 210),
            F.instruction("destination", geometry[60]),
        ])])
        #expect(continues(short) == 0)
    }

    @Test func destinationSideTellsLeftFromRightOfTheFinalHeading() {
        let route = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline([(0, 300)]))])
        let end = route.point(at: route.length)
        let beside = { (heading: Double) in Geodesy.project(end, speedMps: 15, headingDeg: heading, seconds: 1) }
        #expect(Announcer.destinationSide(route, beside(90)) == .right)
        #expect(Announcer.destinationSide(route, beside(270)) == .left)
        #expect(Announcer.destinationSide(route, beside(0)) == nil)
    }
}

struct AnnouncementTextTests {
    private let route = NavRoute([F.cityDrive()])

    @Test func saysTheDistanceAndTheActionMidSentence() {
        var right = route.steps[1]
        right.instruction.streetName = "Market St"
        let text = Phrases.text(.maneuver(ManeuverPrompt(phase: .approach, step: right, distance: 160)), metric: false, translate: en)
        #expect(text == "In 500 feet, turn right onto Market St")
    }

    @Test func chainsACloseFollowUpTurn() {
        let prompt = ManeuverPrompt(phase: .now, step: route.steps[1], distance: 20, then: route.steps[2])
        #expect(Phrases.text(.maneuver(prompt), metric: false, translate: en) == "Turn right, then turn left")
    }

    @Test func usesSingularUnitsAndTheDestinationSide() {
        #expect(Phrases.text(.arrive(distance: 1609, side: .left), metric: false, translate: en) == "In 1 mile, your destination is on the left")
    }

    @Test func warnsOfPedestriansOnADrivenTurn() {
        let prompt = ManeuverPrompt(phase: .now, step: route.steps[1], distance: 20, pedestrians: true)
        #expect(Phrases.text(.maneuver(prompt), metric: false, translate: en) == "Turn right, and watch for pedestrians")
    }

    @Test func readsRerouteAndTurnAround() {
        #expect(Phrases.text(.reroute, metric: false, translate: en) == "Rerouting")
        #expect(Phrases.text(.turnAround(heading: .south, road: "Main Street"), metric: false, translate: en)
            == "Turn around, then head south on Main Street")
        #expect(Phrases.text(.turnAround(heading: .west, road: nil), metric: false, translate: en) == "Turn around, then head west")
    }

    @Test func readsTheHandoffCard() {
        let handoff = Handoff(from: 0, kind: .dockBike, nextMode: "walking", nextDuration: 300, nextEnd: "Union Square", station: "W 4 St")
        #expect(Phrases.text(.handoff(handoff), metric: false, translate: en) == "Dock the bike at W 4 St, then walk 5 min to Union Square")
        let park = Handoff(from: 0, kind: .park, nextMode: "biking", nextDuration: 3900)
        #expect(Phrases.handoffText(park, translate: en) == "Park, then ride 1 hr 5 min")
    }
}

struct InitialInstructionTests {
    @Test func givesTheRouteHeadingImmediatelyOncePerRoute() throws {
        var input = F.cityDrive()
        input.instructions[0].streetName = "Main Street"
        let route = NavRoute([input])
        let announcer = Announcer(route, destination: nil)
        let initial = try #require(announcer.start())
        let start = try #require(startPrompt(initial))
        #expect(start.heading == .north)
        #expect(start.road == "Main Street")
        #expect(Phrases.text(initial, metric: true, translate: en) == "Head north on Main Street")
        #expect(announcer.start() == nil)
        #expect(announcer.update(puckAt(route, 0, 0)).isEmpty)
        announcer.setRoute(route)
        #expect(startPrompt(announcer.start()) != nil)
    }

    @Test func givesAHeadingWithoutInventingAStreetWhenInstructionsAreAbsent() throws {
        let route = NavRoute([NavSegmentInput(mode: "walking", geometry: F.polyline([(90, 500)]))])
        let initial = try #require(Announcer(route, destination: nil).start())
        #expect(Phrases.text(initial, metric: true, translate: en) == "Head east")
    }

    @Test func speaksAnImmediateOpeningTurnInsteadOfStraightOn() throws {
        var input = F.cityDrive()
        input.instructions[0].type = "turn"
        input.instructions[0].modifier = "right"
        input.instructions[0].streetName = "Main Street"
        let initial = try #require(Announcer(NavRoute([input]), destination: nil).start())
        #expect(Phrases.text(initial, metric: true, translate: en) == "Turn right onto Main Street")
    }

    @Test func doesNotRepeatALongStraightContinuationRightAfterTheOpening() throws {
        let geometry = F.polyline([(0, 6000), (90, 500)])
        let route = NavRoute([NavSegmentInput(mode: "driving", geometry: geometry, instructions: [
            F.instruction("start", geometry[0], distance: 6000, duration: 600, streetName: "I 85"),
            F.instruction("turn", geometry[600], modifier: "right", distance: 500, duration: 50),
        ])])
        let announcer = Announcer(route, destination: nil)
        #expect(Phrases.text(try #require(announcer.start()), metric: true, translate: en) == "Head north on I 85")
        #expect(announcer.update(puckAt(route, 0, 0)).isEmpty)
        #expect(!maneuvers(announcer.update(puckAt(route, 5000, 20))).isEmpty)
    }

    @Test func doesNotSpeakAnOpeningDirectionForAnEmptyRoute() {
        #expect(Announcer(NavRoute([]), destination: nil).start() == nil)
    }
}

struct SpeechTimingTests {
    @Test func combinesTurnsAtASlowChosenRateAndSpendsTheirSeparatePrompts() throws {
        var route = NavRoute([F.cityDrive()])
        route.steps[2].startDistance = 750
        let slow = Announcer(route, destination: nil, speechSeconds: { _, _ in 8 / 0.75 })
        let fast = Announcer(route, destination: nil, speechSeconds: { _, _ in 8 / 1.5 })
        let crawling = maneuvers(Announcer(route, destination: nil, speechSeconds: { _, _ in 8 / 0.75 }).update(puckAt(route, 580, 1.4)))
        #expect(try #require(crawling.first).then == nil)

        var walkingInput = F.cityDrive()
        walkingInput.mode = "walking"
        var walkingRoute = NavRoute([walkingInput])
        walkingRoute.steps[2].startDistance = 750
        let walking = Announcer(walkingRoute, destination: nil, speechSeconds: { _, _ in 8 / 0.75 })
        #expect(try #require(maneuvers(walking.update(puckAt(walkingRoute, 590, 1.4))).first).then == nil)

        let combined = try #require(maneuvers(slow.update(puckAt(route, 440, 20))).first)
        #expect(combined.phase == .now)
        #expect(combined.then?.index == 2)
        #expect(try #require(maneuvers(fast.update(puckAt(route, 440, 20))).first).then == nil)
        for s in stride(from: 442.0, to: 750, by: 2) {
            #expect(maneuvers(slow.update(puckAt(route, s, 20))).filter { $0.step.index == 2 }.isEmpty)
        }
        slow.setRoute(route)
        #expect(maneuvers(slow.update(puckAt(route, 650, 20))).contains { $0.step.index == 2 })
    }

    @Test func combinesTheOpeningDirectionWithAnImminentTurnInOnePhrase() throws {
        var route = NavRoute([F.cityDrive()])
        route.steps[1].startDistance = 120
        let announcer = Announcer(route, destination: nil, speechSeconds: { a, _ in
            SpeechRate.durationSec(Phrases.text(a, metric: true, translate: en), rate: 1)
        })
        let opening = try #require(announcer.start())
        #expect(startPrompt(opening)?.then?.index == 1)
        let text = Phrases.text(opening, metric: true, translate: en)
        #expect(text.hasPrefix("Head north, then in "))
        #expect(text.contains("turn right"))
        #expect(maneuvers(announcer.update(puckAt(route, 30, 13.9))).isEmpty)
    }

    @Test func keepsDistantTurnsAndDifferentSegmentsSeparate() throws {
        var route = NavRoute([F.cityDrive()])
        #expect(startPrompt(Announcer(route, destination: nil).start())?.then == nil)
        route.steps[2].startDistance = 650
        route.steps[2].segmentIndex = 1
        #expect(try #require(maneuvers(Announcer(route, destination: nil).update(puckAt(route, 440, 20))).first).then == nil)
    }
}

struct SpokenDistanceTests {
    private let mile = 1609.344

    @Test func milesInTheFractionsPeopleSay() {
        #expect([0.25, 0.6, 0.8, 1, 1.4, 2.6, 12.3].map { Phrases.spokenDistance($0 * mile, metric: false, translate: en) } == [
            "a quarter mile", "half a mile", "three quarters of a mile", "1 mile", "a mile and a half", "2 and a half miles", "12 miles",
        ])
        #expect(Phrases.spokenDistance(0.6 * mile, metric: false, translate: GuidanceTranslator.es) == "media milla")
    }

    @Test func kilometresToTheHalfAndFeetAndMetresAsTheBannerShowsThem() {
        #expect([1000.0, 1600, 3300, 4100].map { Phrases.spokenDistance($0, metric: true, translate: en) }
            == ["1 kilometer", "a kilometer and a half", "3 and a half kilometers", "4 kilometers"])
        #expect(Phrases.spokenDistance(200, metric: false, translate: en) == "650 feet")
        #expect(Phrases.spokenDistance(420, metric: true, translate: en) == "400 meters")
    }
}

struct InstructionTextTests {
    @Test func readsAStepInTheRoutersWordsElseOurs() {
        let at = F.origin
        #expect(InstructionText.stepText(F.instruction("turn", at, modifier: "left", text: "Turn left onto Elm"), translate: en) == "Turn left onto Elm")
        #expect(InstructionText.stepText(F.instruction("turn", at, modifier: "slight-right", streetName: "Elm St"), translate: en) == "Bear right onto Elm St")
        #expect(InstructionText.stepText(F.instruction("escalator", at), translate: en) == "Take the escalator")
    }

    @Test func bannerNamesTheDestinationOnArrivalElseTheRoad() {
        let at = F.origin
        #expect(InstructionText.bannerRoad(F.instruction("destination", at), destination: nil, translate: en) == "Your destination")
        #expect(InstructionText.bannerRoad(F.instruction("destination", at), destination: "Home", translate: en) == "Home")
        #expect(InstructionText.bannerRoad(F.instruction("turn", at, modifier: "left", streetName: "Elm St"), destination: nil, translate: en) == "Elm St")
        #expect(InstructionText.bannerRoad(F.instruction("turn", at, modifier: "left"), destination: nil, translate: en) == "Turn left")
    }

    @Test func readsAnActionMidSentence() {
        #expect(InstructionText.inline("Turn right") == "turn right")
        #expect(InstructionText.inline("") == "")
    }
}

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

struct SpeechRateTests {
    private let text = "In two hundred feet turn right then immediately keep left"

    @Test func keepsThePreferredRateWithEnoughTimeOrNoEstimate() {
        #expect(SpeechRate.navigationRate("Turn left", baseRate: 1.15, availableSec: 20) == 1.15)
        #expect(SpeechRate.navigationRate("Turn left", baseRate: 0.75) == 0.75)
    }

    @Test func speedsUpLongInstructionsInAShortWindowWithinBounds() {
        #expect(SpeechRate.navigationRate(text, baseRate: 1, availableSec: 4) > 1)
        #expect(SpeechRate.navigationRate(text, baseRate: 1, availableSec: 2) == 1.5)
    }

    @Test func estimatesDurationAtTheSelectedSpeedAndRestoresItAfterABusyWindow() {
        #expect(SpeechRate.durationSec(text, rate: 0.75) > SpeechRate.durationSec(text, rate: 1.5))
        #expect(SpeechRate.durationSec("", rate: 1) == 0)
        #expect(SpeechRate.navigationRate(text, baseRate: 1.15, availableSec: 3) == 1.5)
        #expect(SpeechRate.navigationRate(text, baseRate: 1.15, availableSec: 30) == 1.15)
    }

    @Test func boundsInvalidPreferencesAndIgnoresUnusableEstimates() {
        #expect(SpeechRate.navigationRate("Turn left", baseRate: .nan, availableSec: -1) == 1)
        #expect(SpeechRate.navigationRate("Turn left", baseRate: 10, availableSec: .infinity) == 1.5)
    }
}

struct TurnCalloutTests {
    @Test func namesTheRoadTurnedOntoOnTheSideOfTheTurn() throws {
        let geometry = F.polyline([(0, 100), (270, 100)])
        let route = NavRoute([NavSegmentInput(mode: "cycling", geometry: geometry, instructions: [
            F.instruction("depart", geometry[0], distance: 100, duration: 20, streetName: "Sterling Place"),
            F.instruction("turn", geometry[10], modifier: "left", distance: 100, duration: 20, streetName: "Underhill Avenue"),
            F.instruction("destination", geometry.last!),
        ])])
        let step = try #require(route.steps.first { $0.instruction.type == "turn" })
        let callout = TurnCallout(route, step)
        #expect(callout.side == .left)
        #expect(callout.kind == .left)
        #expect(callout.road == .named("Underhill Avenue"))
        #expect(abs(callout.at - step.startDistance) < 0.005)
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
