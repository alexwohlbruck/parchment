import ParchmentKit
import SwiftUI

/// The leg's timeline in the guidance menu (`LiveTripTimeline.vue`): its legs as planned, with the traveller riding the
/// rail at their place along the route.
struct LiveTripTimeline: View {
    let store: GuidanceStore
    let session: GuidanceStore.Session

    @State private var openLegs: Set<Int> = []

    private static let puckSize: CGFloat = 18

    var body: some View {
        let trip = legTrip
        let details = trip.segments.map(LegDetail.init)
        let last = trip.segments.last
        let entries = TripTimeline.entries(
            zip(trip.segments, details).map { $0.timelineLeg($1) },
            waypoints: [],
            origin: { TimelineStop(id: "origin", role: .origin, title: t("directions.leg.start"), time: trip.segments.first?.startTime) },
            destination: {
                TimelineStop(id: "destination", role: .destination, title: session.destination ?? t("directions.leg.destination"),
                             time: last?.endTime)
            },
            stopLabel: t("directions.waypointName.stop")
        )
        TripTimelineView(trip: trip, details: details, entries: entries, context: TripTimelineContext(
            openLegs: openLegs,
            onToggleLeg: { i in if openLegs.contains(i) { openLegs.remove(i) } else { openLegs.insert(i) } },
            highlighted: nil, onHighlight: { _ in }, premium: session.richGuidance, live: nil
        ))
        .overlayPreferenceValue(TimelineNodeBounds.self) { bounds in
            GeometryReader { proxy in
                if let y = puckY(bounds.mapValues { proxy[$0] }) {
                    Circle()
                        .fill(Color(css: store.vehicle(allow3d: false).color, fallback: .accentColor))
                        .overlay(Circle().stroke(.white, lineWidth: 3))
                        .shadow(color: .black.opacity(0.2), radius: 2, y: 1)
                        .frame(width: Self.puckSize, height: Self.puckSize)
                        .position(x: TripRail.width / 2, y: y)
                        .animation(.smooth, value: y)
                        .accessibilityHidden(true)
                }
            }
        }
    }

    /// The leg as a trip of its own, so the timeline lists just its segments.
    private var legTrip: TripOption {
        var trip = session.trip
        trip.segments = session.segments
        trip.startTime = session.segments.first?.startTime ?? trip.startTime
        trip.endTime = session.segments.last?.endTime ?? trip.endTime
        return trip
    }

    /// A ride's stops pin it to the rail where each is drawn, other legs span their card top to bottom; the puck sits
    /// between them by distance along the route.
    private func puckY(_ frames: [TimelineNode: CGRect]) -> CGFloat? {
        guard let s = store.puck?.s else { return nil }
        let segments = frames.keys.compactMap { if case .segment(let i) = $0 { i } else { nil } }.sorted()
        let anchors = segments.flatMap { i -> [TimelineAnchor] in
            guard let frame = frames[.segment(i)], session.route.segments.indices.contains(i) else { return [] }
            let span = session.route.segments[i]
            let stops = store.transitInputs.indices.contains(i) && store.transitInputs[i].mode == "transit"
                ? TransitProgress.rideStops(session.route, segmentIndex: i, segment: store.transitInputs[i]) : []
            let pinned = stops.enumerated().compactMap { k, stop in
                frames[.stop(segment: i, index: k)].map { TimelineAnchor(s: stop.s, y: $0.midY) }
            }
            return pinned.isEmpty
                ? [TimelineAnchor(s: span.startDistance, y: frame.minY), TimelineAnchor(s: span.endDistance, y: frame.maxY)]
                : pinned
        }
        return TimelinePosition.y(anchors, s).map { CGFloat($0) }
    }
}
