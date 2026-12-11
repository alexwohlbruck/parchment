import ParchmentKit
import SwiftUI

/// The leg in the guidance menu as the trip page shows it, live (`LiveTripTimeline.vue`): the strip with the traveller's
/// place, then the trip timeline from the current leg on, with the vehicle riding the rail between the nodes either side.
struct LiveTripTimeline: View {
    @Environment(DirectionsStore.self) private var directions
    let store: GuidanceStore
    let session: GuidanceStore.Session

    @State private var openLegs: Set<Int> = []
    @State private var onScreen = false

    private static let puckWidth: CGFloat = 48
    /// Cards redraw at most once per this many metres travelled.
    private static let progressStep = 5.0

    private var passed: Int { session.passedSegments.count }

    var body: some View {
        let trip = legTrip
        let details = trip.segments.map(LegDetail.init)
        let stops = plannedStops(trip)
        let last = trip.segments.last
        let entries = TripTimeline.entries(
            zip(trip.segments, details).map { $0.timelineLeg($1) },
            waypoints: stops,
            origin: { TimelineStop(id: "origin", role: .origin, title: t("directions.leg.start"), time: trip.segments.first?.startTime) },
            destination: {
                TimelineStop(id: "destination", role: .destination,
                             title: details.last?.end?.label ?? session.destination ?? t("directions.leg.destination"), time: last?.endTime)
            },
            stopLabel: t("directions.waypointName.stop")
        )
        let progress = progress
        VStack(alignment: .leading, spacing: 16) {
            TripStripView(trip: trip, strip: zip(trip.segments, details).map { $0.stripSegment($1) }, stops: stops,
                          colorBy: .constant(nil), showsColorBy: false,
                          progress: progress.offset.map { StripProgress(segment: progress.current, offset: $0) })
            TripTimelineView(trip: trip, details: details, entries: entries, context: TripTimelineContext(
                openLegs: openLegs,
                onToggleLeg: { i in if openLegs.contains(i) { openLegs.remove(i) } else { openLegs.insert(i) } },
                highlighted: nil, onHighlight: { _ in }, premium: session.richGuidance, live: nil, progress: progress
            ))
            .overlayPreferenceValue(TimelineNodeBounds.self) { bounds in
                GeometryReader { proxy in
                    let anchors = anchors(bounds.mapValues { proxy[$0] })
                    SwiftUI.TimelineView(.animation(paused: !onScreen)) { _ in
                        if let s = store.framePuck()?.s, let y = TimelinePosition.y(anchors, s) {
                            puck.position(x: TripRail.width / 2, y: CGFloat(y))
                        }
                    }
                }
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            }
        }
        .onAppear { onScreen = true }
        .onDisappear { onScreen = false }
        .onChange(of: progress.current, initial: true) { _, current in openLegs.insert(current) }
    }

    private var puck: some View {
        let choice = store.vehicle(allow3d: false)
        return VehicleThumbnail(choice: choice)
            .rotationEffect(.degrees(choice.indicator == .arrow ? 180 : 0))
            .frame(width: Self.puckWidth)
    }

    /// The leg as a trip of its own, with the segments a reroute left behind first, so the timeline lists just them.
    private var legTrip: TripOption {
        var trip = session.trip
        trip.segments = session.passedSegments + session.segments
        trip.startTime = trip.segments.first?.startTime ?? trip.startTime
        trip.endTime = trip.segments.last?.endTime ?? trip.endTime
        return trip
    }

    /// The planned request's two stops around this leg, while the guided trip is still the directions list's.
    private func plannedStops(_ trip: TripOption) -> [TimelineStop] {
        guard let planned = directions.trips, planned.trips.contains(where: { $0.id == session.trip.id }) else { return [] }
        let leg = session.legIndex
        guard planned.waypoints.indices.contains(leg) else { return [] }
        let pair = Array(planned.waypoints[leg..<min(leg + 2, planned.waypoints.count)])
        return TimelineStop.stops(pair, start: trip.startTime, end: trip.endTime)
    }

    /// The traveller's segment, metres into it in steps, and the ride being ridden.
    private var progress: TimelineProgress {
        let route = session.route
        let span = store.puck.flatMap { route.segment(at: $0.s) }
        var progress = TimelineProgress(current: passed + (span?.index ?? 0))
        if let span, let s = store.puck?.s {
            progress.offset = max(0, ((s - span.startDistance) / Self.progressStep).rounded() * Self.progressStep)
        }
        if case .riding(let ride) = store.transit {
            progress.ridingSegment = ride.segmentIndex + passed
            progress.ridingPassed = ride.passed
        }
        return progress
    }

    /// Every node drawn on the rail with the route distance it stands for, top to bottom.
    private func anchors(_ frames: [TimelineNode: CGRect]) -> [TimelineAnchor] {
        let route = session.route
        var rides: [Int: [RideStop]] = [:]
        func span(_ segment: Int) -> NavSegment? {
            route.segments.indices.contains(segment - passed) ? route.segments[segment - passed] : nil
        }
        func distance(_ node: TimelineNode) -> Double? {
            switch node {
            case .at(let segment, let offset): return span(segment).map { $0.startDistance + offset }
            case .end(let segment): return span(segment)?.endDistance
            case .stop(let segment, let index):
                let i = segment - passed
                guard store.transitInputs.indices.contains(i), route.segments.indices.contains(i) else { return nil }
                let stops = rides[i] ?? TransitProgress.rideStops(route, segmentIndex: i, segment: store.transitInputs[i])
                rides[i] = stops
                return stops.indices.contains(index) ? stops[index].s : nil
            }
        }
        var anchors: [TimelineAnchor] = []
        for (node, frame) in frames {
            if let s = distance(node) { anchors.append(TimelineAnchor(s: s, y: Double(frame.midY))) }
        }
        return anchors.sorted { a, b in a.y == b.y ? a.s < b.s : a.y < b.y }
    }
}
