import CarPlay
import MapKit
import ParchmentKit
import UIKit

/// Guidance on the car (14h-b): a `CPNavigationSession` that mirrors `GuidanceStore`, never owns it. The maneuver,
/// road, distance and statuses come from the same state the phone banner reads.
@MainActor
final class CarGuidance {
    private let template: CPMapTemplate
    private let map: CarMapController
    private let store = GuidanceStore.shared
    private let offers = AlternativeRoutesStore.shared
    private let app = AppStore.shared

    private var navigation: CPNavigationSession?
    private var trip: CPTrip?
    private var sessionStart: Date?
    private var shownManeuvers: String?
    private var shownStatus: String?
    private var shownTrip: CarEstimates.Shown?
    private var shownStep: CarEstimates.Shown?
    private var maneuver: CPManeuver?
    private var phoneOnlyAlert: CPNavigationAlert?
    private var offerAlert: (offer: AlternativeRoutesStore.Offer, alert: CPNavigationAlert)?
    private var continueAlert: CPNavigationAlert?

    /// The previewed trip, when guidance starts from the car, so the session continues the card the driver chose.
    var startingTrip: CPTrip?

    /// Bar buttons change between browsing and guiding.
    var onGuidingChange: ((Bool) -> Void)?
    var isGuiding: Bool { navigation != nil }

    init(template: CPMapTemplate, map: CarMapController) {
        self.template = template
        self.map = map
    }

    /// Lanes show as a second card within this distance of the turn.
    static let lanesWithin = 800.0

    func update() {
        updatePhoneOnly()
        guard let session = store.session, Self.drives(session) else { return end() }
        if sessionStart != session.startedAt { begin(session) }
        guard let navigation else { return }
        map.setGuiding(session.route, travelled: store.puck?.s ?? 0)
        navigation.currentRoadNameVariants = roadNames(session)
        if let status = status(session) {
            if shownStatus != status.key {
                shownStatus = status.key
                shownManeuvers = nil
                navigation.pauseTrip(for: status.reason, description: status.text, turnCardColor: Self.cardColor)
            }
        } else {
            showManeuvers(session, navigation)
        }
        updateTripEstimates(session)
        updateOffer()
        updateContinue()
    }

    // MARK: Starting and ending

    private static func drives(_ session: GuidanceStore.Session) -> Bool {
        session.segments.contains { TravelMode.canonical($0.mode) == "driving" }
    }

    private func begin(_ session: GuidanceStore.Session) {
        navigation?.finishTrip()
        sessionStart = session.startedAt
        shownManeuvers = nil
        shownStatus = nil
        shownTrip = nil
        let trip = Self.trip(session)
        self.trip = trip
        template.hideTripPreviews()
        map.clearPreview()
        navigation = template.startNavigationSession(for: trip)
        onGuidingChange?(true)
    }

    private func end() {
        guard let navigation else { return map.setGuiding(nil, travelled: 0) }
        if store.endedAtPlace != nil || store.status == .arrived { navigation.finishTrip() } else { navigation.cancelTrip() }
        self.navigation = nil
        trip = nil
        sessionStart = nil
        maneuver = nil
        dismissAlerts()
        map.setGuiding(nil, travelled: 0)
        onGuidingChange?(false)
    }

    /// The car's End: the same stop as the phone's.
    func endFromCar() {
        store.stop()
    }

    private static func trip(_ session: GuidanceStore.Session) -> CPTrip {
        let item = { (point: Coordinates?, name: String?) -> MKMapItem in
            let location = CLLocation(latitude: point?.lat ?? 0, longitude: point?.lng ?? 0)
            let mapItem = MKMapItem(location: location, address: nil)
            mapItem.name = name
            return mapItem
        }
        let choice = CPRouteChoice(summaryVariants: [session.destination ?? t("guidance.arrival.destination")],
                                   additionalInformationVariants: [], selectionSummaryVariants: [])
        return CPTrip(origin: item(session.route.points.first, nil), destination: item(session.route.points.last, session.destination),
                      routeChoices: [choice])
    }

    private static func key(_ route: NavRoute) -> String {
        "\(route.points.count):\(Int(route.length)):\(route.steps.count)"
    }

    // MARK: Statuses

    private struct Status {
        var key: String
        var reason: CPNavigationSession.PauseReason
        var text: String
    }

    /// What replaces the maneuver, as the phone banner's headline (`ManeuverBanner.headline`).
    private func status(_ session: GuidanceStore.Session) -> Status? {
        if store.isLocationOff { return Status(key: "locationOff", reason: .locating, text: t("guidance.background.locationOff")) }
        if store.isWaitingForLocation { return Status(key: "waiting", reason: .locating, text: t("guidance.waitingForLocation")) }
        if let puck = store.puck, TravelMode.canonical(session.route.segment(at: puck.s)?.mode ?? "driving") != "driving" {
            return Status(key: "handoff", reason: .proceedToRoute, text: t("guidance.car.handoff.phone"))
        }
        switch store.status {
        case .arrived: return Status(key: "arrived", reason: .arrived, text: t("guidance.banner.arrived"))
        case .away: return Status(key: "away", reason: .proceedToRoute, text: t("guidance.banner.awayHint"))
        case .rerouting: return Status(key: "rerouting", reason: .rerouting, text: t("guidance.banner.rerouting"))
        case .navigating:
            guard store.isOffRoute else { return nil }
            if ConnectivityService.shared.status.isOffline {
                return Status(key: "offRouteOffline", reason: .proceedToRoute, text: t("guidance.car.offline.reroute"))
            }
            return Status(key: "offRoute", reason: .proceedToRoute, text: t("guidance.banner.offRouteHint"))
        }
    }

    // MARK: Maneuvers

    private var metric: Bool { app.unitSystem == .metric }

    private func roadNames(_ session: GuidanceStore.Session) -> [String] {
        if store.isSignalLost { return [t("guidance.signalLost")] }
        guard let s = store.puck?.s, let road = GuidanceText.road(GuidanceDisplay.roadLabel(session.route, s)) else { return [] }
        return [road]
    }

    private func showManeuvers(_ session: GuidanceStore.Session, _ navigation: CPNavigationSession) {
        let key = Self.key(session.route)
        let next = store.summary?.next
        let lanes = laneCard(session)
        let then = lanes == nil ? store.summary?.then : nil
        let cards = "\(next?.index ?? -1)|\(then?.index ?? -1)|\(lanes == nil ? 0 : 1)|\(store.turnAround == nil ? 0 : 1)|\(key)"
        if cards != shownManeuvers {
            shownManeuvers = cards
            shownStep = nil
            var upcoming: [CPManeuver] = []
            if let cue = store.turnAround {
                upcoming.append(turnAroundManeuver(cue))
            } else if let next {
                let turn = maneuver(next, session)
                if let lanes { turn.linkedLaneGuidance = lanes.guidance }
                upcoming.append(turn)
                if let lanes { upcoming.append(lanes.card) } else if let then { upcoming.append(maneuver(then, session)) }
            }
            maneuver = upcoming.first
            navigation.upcomingManeuvers = upcoming
            navigation.currentLaneGuidance = lanes?.guidance
            if let lanes { navigation.add([lanes.guidance]) }
            navigation.add(upcoming)
            shownStatus = nil
        }
        updateStepEstimates(navigation)
    }

    private func maneuver(_ step: NavStep, _ session: GuidanceStore.Session) -> CPManeuver {
        let maneuver = CPManeuver()
        let instruction = step.instruction
        let s = store.puck?.s ?? 0
        let rich = store.nextInstruction
        let road = GuidanceText.nextRoad(session.route, step, s: s, rich: rich, destination: session.destination)
        let named = rich != nil || instruction.kind == .arrive || CarManeuvers.namesRoad(session.route, step, s: s)
        let action = t("guidance.voice.maneuvers.\(instruction.kind.rawValue)")
        let variants = CarManeuvers.instructionVariants(road: road, named: named, action: action)
        let roundabout = Roundabouts.shape(session.route, step)
        let symbol = CarGlyphs.maneuver(instruction.kind, exit: instruction.exitNumber, roundabout: roundabout,
                                        drivingSide: session.route.drivingSide)
        maneuver.instructionVariants = variants
        maneuver.symbolImage = symbol
        maneuver.dashboardInstructionVariants = variants
        maneuver.dashboardSymbolImage = symbol
        maneuver.maneuverType = CarManeuvers.type(instruction)
        maneuver.trafficSide = CarManeuvers.trafficSide(session.route.drivingSide)
        maneuver.junctionType = instruction.kind == .roundabout ? .roundabout : .intersection
        if let exit = roundabout?.exitAngle ?? CarManeuvers.exitAngle(session.route, at: step.startDistance) {
            maneuver.junctionExitAngle = Measurement(value: exit, unit: .degrees)
            maneuver.junctionElementAngles = [Measurement(value: CarManeuvers.entryAngle, unit: .degrees)]
        }
        if let road { maneuver.roadFollowingManeuverVariants = [road] }
        if let exit = CarManeuvers.exitLabel(instruction) { maneuver.highwayExitLabel = exit }
        maneuver.cardBackgroundColor = Self.cardColor
        maneuver.initialTravelEstimates = CPTravelEstimates(
            distanceRemaining: CarEstimates.displayed(instruction.distance, metric: metric),
            distanceRemainingToDisplay: CarEstimates.displayed(instruction.distance, metric: metric), timeRemaining: instruction.duration)
        return maneuver
    }

    private func turnAroundManeuver(_ cue: TurnAroundCue) -> CPManeuver {
        let maneuver = CPManeuver()
        maneuver.instructionVariants = [t("guidance.banner.turnAround")]
        maneuver.symbolImage = CarGlyphs.maneuver(.uturn, drivingSide: store.followed?.drivingSide ?? .right)
        maneuver.dashboardInstructionVariants = maneuver.instructionVariants
        maneuver.dashboardSymbolImage = maneuver.symbolImage
        maneuver.maneuverType = .uTurnWhenPossible
        maneuver.cardBackgroundColor = Self.cardColor
        return maneuver
    }

    /// A card holding only the lane strip, in place of Then, near a turn with a lane plan.
    private func laneCard(_ session: GuidanceStore.Session) -> (card: CPManeuver, guidance: CPLaneGuidance)? {
        guard let plan = store.lanesAhead, let next = store.summary?.next, let distance = store.summary?.distanceToNext,
              distance <= Self.lanesWithin else { return nil }
        let card = CPManeuver()
        card.symbolImage = CarGlyphs.lanes(plan, kind: next.instruction.kind)
        card.instructionVariants = []
        card.cardBackgroundColor = Self.cardColor
        let guidance = CPLaneGuidance()
        guidance.lanes = CarManeuvers.lanes(plan, kind: next.instruction.kind).map(Self.lane)
        guidance.instructionVariants = [t("guidance.voice.maneuvers.\(next.instruction.kind.rawValue)")]
        card.linkedLaneGuidance = guidance
        return (card, guidance)
    }

    private static func lane(_ lane: CarLane) -> CPLane {
        let angles = lane.angles.map { Measurement(value: $0, unit: UnitAngle.degrees) }
        guard let highlighted = lane.highlighted, lane.status != .notGood else { return CPLane(angles: angles) }
        return CPLane(angles: angles, highlightedAngle: Measurement(value: highlighted, unit: .degrees), isPreferred: lane.status == .preferred)
    }

    // MARK: Estimates

    private func stepEstimates() -> CPTravelEstimates? {
        guard let meters = store.summary?.distanceToNext else { return nil }
        let seconds = store.puck.map { $0.speed > 1 ? meters / $0.speed : 0 } ?? 0
        return CPTravelEstimates(distanceRemaining: CarEstimates.displayed(meters, metric: metric),
                                 distanceRemainingToDisplay: CarEstimates.displayed(meters, metric: metric), timeRemaining: seconds)
    }

    private func updateStepEstimates(_ navigation: CPNavigationSession) {
        guard let maneuver, let meters = store.summary?.distanceToNext, let estimates = stepEstimates() else { return }
        let shown = CarEstimates.shown(remainingSeconds: estimates.timeRemaining, remainingMeters: meters, metric: metric)
        guard shown != shownStep else { return }
        shownStep = shown
        navigation.updateEstimates(estimates, for: maneuver)
    }

    private func tripEstimates(_ session: GuidanceStore.Session) -> CPTravelEstimates? {
        guard let summary = store.summary else { return nil }
        return CPTravelEstimates(distanceRemaining: CarEstimates.displayed(summary.remainingMeters, metric: metric),
                                 distanceRemainingToDisplay: CarEstimates.displayed(summary.remainingMeters, metric: metric),
                                 timeRemaining: summary.remainingSeconds)
    }

    private func updateTripEstimates(_ session: GuidanceStore.Session) {
        guard let trip, let summary = store.summary, let estimates = tripEstimates(session) else { return }
        let color = CarEstimates.timeColor(remainingSeconds: summary.remainingSeconds, plannedArrival: session.segments.last?.endTime)
        let shown = CarEstimates.shown(remainingSeconds: summary.remainingSeconds, remainingMeters: summary.remainingMeters, metric: metric,
                                       color: color)
        guard shown != shownTrip else { return }
        shownTrip = shown
        let remaining: CPTimeRemainingColor = switch color {
        case .onTime: .green
        case .late: .orange
        case .veryLate: .red
        }
        template.update(estimates, for: trip, with: remaining)
    }

    // MARK: Alerts

    /// Maps' guidance green, deeper at night, as the phone banner.
    static let cardColor = UIColor { $0.userInterfaceStyle == .dark
        ? UIColor(red: 0.07, green: 0.30, blue: 0.19, alpha: 1) : UIColor(red: 0.11, green: 0.42, blue: 0.27, alpha: 1) }

    private func updateOffer() {
        let offer = offers.offer
        if let shown = offerAlert, shown.offer.segmentIndex != offer?.segmentIndex || offer == nil {
            offerAlert = nil
            template.dismissNavigationAlert(animated: true) { _ in }
        }
        guard let offer, offerAlert == nil else { return }
        let alert = CPNavigationAlert(
            titleVariants: [t("guidance.alternatives.faster", ["duration": DurationFormat.long(offer.saved)])],
            subtitleVariants: offer.via.map { [t("guidance.alternatives.via", ["street": $0])] } ?? [],
            image: nil,
            primaryAction: CPAlertAction(title: t("guidance.alternatives.switch"), style: .default) { [offers] _ in offers.accept() },
            secondaryAction: nil,
            duration: AlternativeRoutesStore.offerSeconds)
        offerAlert = (offer, alert)
        template.present(navigationAlert: alert, animated: true)
    }

    /// The car's own dismissal of the offer dismisses the phone's too.
    func alertDismissed(_ alert: CPNavigationAlert, byUser: Bool) {
        if let shown = offerAlert, shown.alert === alert {
            offerAlert = nil
            if byUser, offers.offer != nil { offers.dismiss() }
        }
        if alert === continueAlert { continueAlert = nil }
        if alert === phoneOnlyAlert { phoneOnlyAlert = nil }
    }

    /// At a stop with a leg after it: one Continue.
    private func updateContinue() {
        let waiting = store.status == .arrived && store.nextLeg != nil
        if !waiting {
            if continueAlert != nil { template.dismissNavigationAlert(animated: true) { _ in } }
            continueAlert = nil
            return
        }
        guard continueAlert == nil else { return }
        let time = (store.arrivedAt ?? .now).formatted(date: .omitted, time: .shortened)
        let alert = CPNavigationAlert(
            titleVariants: [t("guidance.arrival.at", ["time": time])], subtitleVariants: store.session?.destination.map { [$0] } ?? [],
            image: nil,
            primaryAction: CPAlertAction(title: t("guidance.arrival.continue"), style: .default) { [store] _ in store.continueToNextLeg() },
            secondaryAction: nil, duration: 0)
        continueAlert = alert
        template.present(navigationAlert: alert, animated: true)
    }

    /// Walking, cycling and transit stay on the phone: one line that stays until dismissed.
    private func updatePhoneOnly() {
        let mode = store.session.flatMap { Self.drives($0) ? nil : TravelMode.canonical($0.mode) }
            ?? store.roam.flatMap { $0.mode.rawValue == "driving" ? nil : TravelMode.canonical($0.mode.rawValue) }
        guard let mode, ["walking", "cycling", "transit"].contains(mode) else {
            if phoneOnlyAlert != nil { template.dismissNavigationAlert(animated: true) { _ in } }
            phoneOnlyAlert = nil
            return
        }
        guard phoneOnlyAlert == nil else { return }
        let alert = CPNavigationAlert(
            titleVariants: [t("guidance.car.phoneOnly.\(mode)")], subtitleVariants: [], image: nil,
            primaryAction: CPAlertAction(title: t("guidance.arrival.done"), style: .default) { _ in },
            secondaryAction: nil, duration: 0)
        phoneOnlyAlert = alert
        template.present(navigationAlert: alert, animated: true)
    }

    private func dismissAlerts() {
        if offerAlert != nil || continueAlert != nil { template.dismissNavigationAlert(animated: false) { _ in } }
        offerAlert = nil
        continueAlert = nil
    }
}
