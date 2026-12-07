import Foundation

/// Guidance's voice: the announcement schedule for the route, each prompt's words and delivery under the mode's sound
/// setting, and the speech queue.
final class GuidanceVoiceController: GuidanceVoice {
    static let shared = GuidanceVoiceController()

    private let speech: SpeechService
    private let settings: GuidanceSettingsStore
    private var announcer: Announcer?
    private var route: NavRoute?

    init(speech: SpeechService = .shared, settings: GuidanceSettingsStore = .shared) {
        self.speech = speech
        self.settings = settings
    }

    private var metric: Bool { AppStore.shared.unitSystem == .metric }

    func started(_ session: GuidanceStore.Session) {
        speech.stop()
        speech.voice = settings.speech.voice(for: AppLanguage.current.rawValue)
        route = session.route
        announcer = Announcer(session.route, destination: session.route.points.last)
    }

    func stopped() {
        speech.stop()
        announcer = nil
        route = nil
    }

    func routeChanged(_ route: NavRoute) {
        self.route = route
        announcer?.setRoute(route)
    }

    func tick(_ store: GuidanceStore, now: Double) {
        guard let puck = store.puck, let announcer else { return }
        if let route = store.session?.route, route != self.route { routeChanged(route) }
        if let start = announcer.start() { say(start, puck: puck) }
        for announcement in announcer.update(puck) { say(announcement, puck: puck) }
    }

    func rerouting() { say(.reroute, puck: nil) }

    func arrived() { say(.arrived(side: route.flatMap { Announcer.destinationSide($0, $0.points.last) }), puck: nil) }

    func handoff(_ handoff: Handoff) { say(.handoff(handoff), puck: nil) }

    func isMuted(_ mode: String) -> Bool { settings.soundMode(mode) == .silent }

    private func say(_ announcement: Announcement, puck: PuckState?) {
        guard let route else { return }
        let s = puck?.s ?? 0
        let text = Phrases.text(announcement, metric: metric)
        guard !text.isEmpty, let utterance = SpeechDelivery.utterance(
            announcement, text: text, travelMode: GuidanceDisplay.travelMode(route, s), steps: route.steps, s: s,
            speed: puck?.speed ?? 0, preferences: settings.guidance, speech: settings.speech
        ) else { return }
        speech.speak(utterance)
    }

    /// Settings' Listen.
    func preview(_ text: String) {
        speech.voice = settings.speech.voice(for: AppLanguage.current.rawValue)
        speech.speak(Utterance(text: text, rate: settings.speech.rate, maxAgeSec: 10, urgent: false, isAlert: true))
    }
}
