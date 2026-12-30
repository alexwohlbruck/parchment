import Foundation

public nonisolated enum GuidanceActivityContent {
    /// The card's content from progress, formatted as the banner formats it.
    public static func make(status: GuidanceActivityAttributes.Status, summary: ProgressSummary?, route: NavRoute, puck: PuckState?,
                     arrival: Date, muted: Bool, destination: String? = nil, metric: Bool) -> GuidanceActivityAttributes.ContentState {
        let next = summary?.next
        let distance = summary?.distanceToNext.map { GuidanceDisplay.bannerDistance($0, metric: metric) }
        let headline: String? = switch status {
        case .navigating: puck == nil ? t("guidance.waitingForLocation") : nil
        case .signalLost: nil
        case .locationOff: t("guidance.background.locationOff")
        case .rerouting: t("guidance.banner.rerouting")
        case .offRoute: t("guidance.banner.offRoute")
        case .away: t("guidance.banner.away")
        case .arrived: t("guidance.banner.arrived")
        }
        let road = next.flatMap { GuidanceText.nextRoad(route, $0, s: puck?.s ?? 0, destination: destination) }
        let remaining = summary.map { DurationFormat.long($0.remainingSeconds) } ?? ""
        return GuidanceActivityAttributes.ContentState(
            status: status, maneuver: next?.instruction.kind.rawValue ?? ManeuverKind.straight.rawValue,
            roundaboutExit: next?.instruction.exitNumber,
            distance: distance.map(GuidanceText.distance) ?? "", road: road, headline: headline,
            arrival: arrival, remaining: remaining, muted: muted
        )
    }

    /// The transit stage on the card: while `worded`, its headline and detail take the turn's place, and a wait's
    /// headline is left to the card's own countdown.
    public static func addTransit(_ content: inout GuidanceActivityAttributes.ContentState, stage: TransitStage,
                                  segments: [TransitSegmentInput], worded: Bool, nowMs: Double) {
        let segment = segments.indices.contains(stage.segmentIndex) ? segments[stage.segmentIndex] : nil
        let afterRide = segments.prefix(stage.segmentIndex).contains { $0.mode == "transit" }
        content.transit = GuidanceActivityProgress.transit(stage, segment: segment, afterRide: afterRide)
        guard worded, let headline = TransitStageText.headline(stage, nowMs: nowMs) else { return }
        content.headline = content.transit?.stage == .waiting ? nil : headline
        content.road = TransitStageText.detail(stage, segment: segment)
    }
}

nonisolated extension GuidanceActivityContent {
    /// A segment giving way to the next (park, unlock a bike, get in the car) takes the turn's place on the card.
    public static func addHandoff(_ content: inout GuidanceActivityAttributes.ContentState, _ handoff: Handoff) {
        let parts = Phrases.handoffParts(handoff)
        content.handoff = handoff.kind.rawValue
        content.headline = parts.action
        content.road = parts.then
        content.distance = ""
    }
}

/// The banner's words for a distance and a road.
public nonisolated enum GuidanceText {
    public static func distance(_ distance: SpokenDistance) -> String {
        "\(distance.value) \(t("guidance.units.\(distance.unit.rawValue)"))"
    }

    public static func road(_ label: RoadLabel) -> String? {
        switch label {
        case .named(let name, let ref): ref.map { "\(name) (\($0))" } ?? name
        case .generic(let key): t("guidance.roads.\(key)")
        }
    }

    /// What the banner names under the distance to `next`: the destination when it's the arrival.
    public static func nextRoad(_ route: NavRoute, _ next: NavStep, s: Double, destination: String?) -> String? {
        if next.instruction.kind == .arrive { return InstructionText.bannerRoad(next.instruction, destination: destination) }
        return road(GuidanceDisplay.stepRoad(route, next, s))
    }
}
