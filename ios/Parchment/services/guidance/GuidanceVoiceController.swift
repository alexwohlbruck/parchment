import Foundation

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
    }

    func tick(_ store: GuidanceStore, now: Double) {
        guard let puck = store.puck, let announcer else { return }
        if let route = store.session?.route, route != self.route { routeChanged(route) }
        lanes = store.lanePlans
        if let start = announcer.start() { say(start, puck: puck) }
        for announcement in announcer.update(puck) { say(announcement, puck: puck) }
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

    private func say(_ announcement: Announcement, puck: PuckState?) {
        guard let route else { return }
        let s = puck?.s ?? 0
        let text = RichAnnouncement.speech(announcement, RichSource(route: route, from: s, speed: puck?.speed ?? 0, lanes: lanes, home: home,
                                                                         destinationSide: Announcer.destinationSide(route, route.points.last)),
                                           premium: premium, metric: metric)
        guard !text.isEmpty, let utterance = SpeechDelivery.utterance(
            announcement, text: text, travelMode: GuidanceDisplay.travelMode(route, s), steps: route.steps, s: s,
            speed: puck?.speed ?? 0, preferences: settings.guidance, speech: settings.speech
        ) else { return }
        speech.speak(utterance)
    }

    /// Settings' Listen, in `source` or the chosen voice.
    func preview(_ text: String, source: VoiceSource? = nil) {
        speech.speak(Utterance(text: text, rate: settings.speech.rate, maxAgeSec: 10, urgent: false, isAlert: true),
                     source: source ?? settings.voiceSource(AppLanguage.current.rawValue))
    }
}
