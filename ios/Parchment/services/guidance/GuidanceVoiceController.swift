import Foundation
import ParchmentKit

/// Guidance's voice: the announcement schedule for the route, each prompt's words and delivery under the mode's sound
/// setting, and the speech queue.
final class GuidanceVoiceController: GuidanceVoice {
    static let shared = GuidanceVoiceController()

    private let speech: SpeechService
    private let settings: GuidanceSettingsStore
    private var announcer: Announcer?
    private var route: NavRoute?
    private var premium = false
    private var home = false
    private var lanes: [Int: LanePlan] = [:]
    private var borders: [BorderCrossing] = []
    private var welcomed: Set<Int> = []
    private var preparedStep: Int?
    /// The warning last spoken for each upcoming maneuver, so the prompt at it doesn't say it again.
    private var warned: [Int: String] = [:]

    init(speech: SpeechService = .shared, settings: GuidanceSettingsStore = .shared) {
        self.speech = speech
        self.settings = settings
    }

    private var metric: Bool { AppStore.shared.unitSystem == .metric }

    func started(_ session: GuidanceStore.Session) {
        speech.stop()
        speech.source = settings.voiceSource(AppLanguage.current.rawValue)
        route = session.route
        premium = session.richGuidance
        home = session.headingHome
        lanes = [:]
        welcomed = []
        borders = premium ? Borders.crossings(session.route) : []
        announcer = Announcer(session.route, destination: session.route.points.last)
        preparedStep = nil
        warned = [:]
    }

    func stopped() {
        speech.stop()
        announcer = nil
        route = nil
        borders = []
    }

    func routeChanged(_ route: NavRoute) {
        self.route = route
        if premium { borders = Borders.crossings(route) }
        announcer?.setRoute(route)
        preparedStep = nil
        warned = [:]
    }

    func tick(_ store: GuidanceStore, now: Double) {
        guard let puck = store.puck, let announcer else { return }
        if let route = store.session?.route, route != self.route { routeChanged(route) }
        lanes = store.lanePlans
        if let start = announcer.start() { say(start, puck: puck) }
        for announcement in announcer.update(puck) { say(announcement, puck: puck) }
        prepareNextTurn(puck)
        welcomeAcrossBorder(store, puck: puck)
    }

    /// "Welcome to Canada" once just past each border, as guidance rather than an alert.
    private func welcomeAcrossBorder(_ store: GuidanceStore, puck: PuckState) {
        guard let crossing = Borders.due(borders, s: puck.s), welcomed.insert(Int(crossing.s.rounded())).inserted,
              let mode = store.session?.mode, settings.soundMode(mode) == .all,
              let region = Borders.regionName(crossing, countryName: { CountryCodes.name($0, locale: Locale(identifier: AppLanguage.current.rawValue)) })
        else { return }
        speech.speak(Utterance(text: Borders.welcome(region), rate: settings.speech.rate, maxAgeSec: 10, urgent: false, isAlert: false))
    }

    func rerouting() { say(.reroute, puck: nil) }

    func arrived() { say(.arrived(side: route.flatMap { Announcer.destinationSide($0, $0.points.last) }), puck: nil) }

    func handoff(_ handoff: Handoff) { say(.handoff(handoff), puck: nil) }

    func announce(_ announcement: Announcement) { say(announcement, puck: nil) }

    func following(_ route: NavRoute) {
        if announcer != nil || self.route == nil { speech.source = settings.voiceSource(AppLanguage.current.rawValue) }
        announcer = nil
        premium = false
        borders = []
        self.route = route
    }

    func isMuted(_ mode: String) -> Bool { settings.soundMode(mode) == .silent }

    /// Renders the next turn's "now" prompt ahead, so a neural voice has it ready when it's due.
    private func prepareNextTurn(_ puck: PuckState) {
        guard let route, route.steps.indices.contains(puck.stepIndex + 1) else { return }
        let next = route.steps[puck.stepIndex + 1]
        guard next.index != preparedStep, next.instruction.kind != .arrive else { return }
        preparedStep = next.index
        if let utterance = utterance(.maneuver(ManeuverPrompt(phase: .now, step: next, distance: 0)), puck: puck) { speech.prepare(utterance) }
    }

    private func say(_ announcement: Announcement, puck: PuckState?) {
        if let cue = WatchCues.cue(announcement) { WatchLinkService.shared.cue(cue) }
        if let utterance = utterance(announcement, puck: puck) {
            speech.speak(utterance)
        } else if let route, let text = text(announcement, puck: puck),
                  SpeechDelivery.isAnnounced(settings.guidance.soundMode(for: GuidanceDisplay.travelMode(route, puck?.s ?? 0)), announcement,
                                             screenReader: AccessibilityAnnouncer.isScreenReaderRunning) {
            AccessibilityAnnouncer.announce(text, priority: announcement.maneuver == nil ? .default : .high)
        }
    }

    private func text(_ announcement: Announcement, puck: PuckState?) -> String? {
        guard let text = speechText(announcement, puck: puck) else { return nil }
        guard case .maneuver(let prompt) = announcement else { return text }
        guard prompt.phase == .now else {
            warned[prompt.step.index] = text
            return text
        }
        var alone = prompt
        alone.then = nil
        let own = prompt.then == nil ? text : speechText(.maneuver(alone), puck: puck) ?? text
        return Phrases.unrepeated(text, own: own, said: warned[prompt.step.index], kind: prompt.step.instruction.kind)
    }

    private func speechText(_ announcement: Announcement, puck: PuckState?) -> String? {
        guard let route else { return nil }
        let s = puck?.s ?? 0
        let text = RichAnnouncement.speech(announcement, RichSource(route: route, from: s, speed: puck?.speed ?? 0, lanes: lanes, home: home,
                                                                         destinationSide: Announcer.destinationSide(route, route.points.last)),
                                           premium: premium, metric: metric)
        return text.isEmpty ? nil : RoadNumbers.spoken(text, language: AppLanguage.current.rawValue)
    }

    private func utterance(_ announcement: Announcement, puck: PuckState?) -> Utterance? {
        guard let route, let text = text(announcement, puck: puck) else { return nil }
        let s = puck?.s ?? 0
        return SpeechDelivery.utterance(
            announcement, text: text, travelMode: GuidanceDisplay.travelMode(route, s), steps: route.steps, s: s,
            speed: puck?.speed ?? 0, preferences: settings.guidance, speech: settings.speech
        )
    }

    /// Settings' Listen, in `source` or the chosen voice.
    func preview(_ text: String, source: VoiceSource? = nil) {
        speech.speak(Utterance(text: text, rate: settings.speech.rate, maxAgeSec: 10, urgent: false, isAlert: true),
                     source: source ?? settings.voiceSource(AppLanguage.current.rawValue))
    }
}
