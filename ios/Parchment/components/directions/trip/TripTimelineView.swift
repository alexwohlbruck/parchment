import ParchmentKit
import SwiftUI

/// A stop the traveller asked for, as the timeline shows it (`useTripWaypoints`).
struct TimelineStop: TimelineWaypoint {
    var id: String
    var role: WaypointRole
    var title: String
    var place: Place?
    var time: Date?

    /// The request's stops, named, with the trip's start on the origin and its end on the destination.
    @MainActor static func stops(_ waypoints: [PlannedWaypoint], start: Date, end: Date) -> [TimelineStop] {
        var via = 0
        return waypoints.enumerated().map { i, wp in
            let role: WaypointRole = i == 0 ? .origin : i == waypoints.count - 1 ? .destination : .via
            let fallback = switch role {
            case .origin: t("directions.waypointName.origin")
            case .destination: t("directions.waypointName.destination")
            case .via: { via += 1; return t("directions.waypointName.numbered", ["n": via]) }()
            }
            let place = wp.place.flatMap { Waypoints.currentLocationId == $0.id ? nil : $0 }
            return TimelineStop(id: wp.id, role: role, title: wp.name.trimmingCharacters(in: .whitespaces).nilIfEmpty ?? fallback, place: place,
                            time: role == .origin ? start : role == .destination ? end : nil)
        }
    }
}

/// How the trip page's timeline behaves: which legs are open, the pressed turn, and premium detail.
struct TripTimelineContext {
    var openLegs: Set<Int>
    var onToggleLeg: (Int) -> Void
    var highlighted: InstructionKey?
    var onHighlight: (InstructionKey?) -> Void
    var premium: Bool
    /// Live transit on the trip page (14c); nil draws the trip as planned.
    var live: TripLiveContext?
}

/// What the timeline shows of live transit: each ride's board and alerts, and how to move the trip onto another run.
struct TripLiveContext {
    var now: Date
    var cards: (Int) -> [(DepartureBoard.Option, DepartureBoard.Card)]
    var alerts: (Int) -> [ServiceAlert]
    var busy: Bool
    var onChoose: (Int, Double) -> Void
}

/// A place on the rail guidance can pin the traveller to: a leg's card, or a stop in a ride's card by its index from the
/// boarding stop.
enum TimelineNode: Hashable {
    case segment(Int)
    case stop(segment: Int, index: Int)
}

/// Where each leg's card and each ride's stops sit, so guidance can place the traveller on the rail.
struct TimelineNodeBounds: PreferenceKey {
    static let defaultValue: [TimelineNode: SwiftUI.Anchor<CGRect>] = [:]
    static func reduce(value: inout [TimelineNode: SwiftUI.Anchor<CGRect>], nextValue: () -> [TimelineNode: SwiftUI.Anchor<CGRect>]) {
        value.merge(nextValue()) { $1 }
    }
}

/// `TripTimeline.vue` as planned: the stops, pickups and place stops on a rail coloured by each leg, and a card per leg.
struct TripTimelineView: View {
    let trip: TripOption
    let details: [LegDetail]
    let entries: [TimelineEntry<TimelineStop>]
    let context: TripTimelineContext

    var body: some View {
        let guidance = trip.segments.map(StationGuidance.Segment.init)
        let tight = TripAdvice.tightChanges(trip.segments.enumerated().map { i, s in
            TripAdvice.ChangeSegment(mode: s.mode, startTime: s.startTime, endTime: s.endTime, duration: s.duration,
                                     waitSeconds: s.waitSeconds, stopName: details[i].departureStop?.name)
        })
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(entries.enumerated()), id: \.offset) { index, entry in
                row(entry, at: index, guidance: guidance, tight: tight)
                    .transformAnchorPreference(key: TimelineNodeBounds.self, value: .bounds) { nodes, bounds in
                        if case .segment(let i) = entry { nodes[.segment(i)] = bounds }
                    }
            }
        }
    }

    @ViewBuilder
    private func row(_ entry: TimelineEntry<TimelineStop>, at index: Int, guidance: [StationGuidance.Segment],
                     tight: [Int: TripAdvice.Tight]) -> some View {
        let above = index > 0 ? TripRail.color(entries, at: index, below: false, segments: trip.segments) : nil
        let below = index < entries.count - 1 ? TripRail.color(entries, at: index, below: true, segments: trip.segments) : nil
        switch entry {
        case .waypoint(let stop, _, _):
            StopRow(place: stop.place, title: stop.title, detail: stop.place.flatMap(Self.detail),
                    time: stop.time, above: above, below: below)
        case .placeStop(let stop):
            placeStop(stop, above: above, below: below)
        case .pickup(_, let mode, let vehicle, let label, let time):
            HandoffRow(systemImage: mode == "driving" ? "car.fill" : "bicycle",
                       verb: t("directions.leg.handoff.\(mode == "driving" ? "getIn" : "getOn")", ["vehicle": vehicle]),
                       label: label, detail: nil, time: time, above: above, below: below)
        case .segment(let i):
            let segment = trip.segments[i]
            if segment.mode == "transit", segment.lineName?.isEmpty == false {
                VStack(alignment: .leading, spacing: 0) {
                    changeAdvice(tight[i], guidance: guidance, index: i, rail: above)
                    TransitLegCard(segment: segment, detail: details[i], railAbove: above, index: i,
                                   boarding: guidance[i].boardingPosition, live: context.live)
                }
            } else {
                LegCard(segment: segment, index: i, detail: details[i], title: legTitle(at: index), context: context, railAbove: above,
                        arrival: arrival(after: i), guidance: guidance)
            }
        }
    }

    /// Above a ride: too little time to change, and how to make the change through the station.
    @ViewBuilder
    private func changeAdvice(_ tight: TripAdvice.Tight?, guidance: [StationGuidance.Segment], index: Int, rail: Color?) -> some View {
        let rows = StationGuidanceRows(segments: guidance, index: index)
        if tight != nil || StationGuidance.transfer(guidance, at: index) != nil || !StationGuidance.walks(guidance, at: index).isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                if let tight {
                    Label(t("directions.advice.tightChangeHere", ["minutes": tight.minutes]), systemImage: "exclamationmark.triangle.fill")
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(TripAdviceStatus.Tone.hurry.color ?? .orange)
                }
                rows
            }
            .padding(.leading, TripRail.width + 10)
            .padding(.bottom, 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(alignment: .leading) { RailBackground(above: rail, below: rail, nodeY: 0) }
        }
    }

    @ViewBuilder
    private func placeStop(_ stop: TripPlaceStop, above: Color?, below: Color?) -> some View {
        let mode = trip.segments[stop.segmentIndex].mode
        let display = PlaceDisplay(stop.place)
        let verb: String? = switch mode {
        case "cycling", "biking": t("directions.leg.handoff.lockUp")
        case "driving": t("directions.leg.handoff.park")
        default: nil
        }
        if let verb {
            HandoffRow(systemImage: mode == "driving" ? "parkingsign" : "lock.fill", verb: verb, label: stop.label,
                       detail: display.summary ?? display.placeType, time: stop.time, above: above, below: below)
        } else {
            StopRow(place: stop.place, title: stop.label, detail: display.summary ?? display.placeType, time: stop.time, above: above, below: below)
        }
    }

    /// A real place's type or address; a link's stub stop has neither worth showing.
    private static func detail(_ place: Place) -> String? {
        guard DirectionsUrl.shareableWaypointId(place.id) != nil else { return nil }
        let display = PlaceDisplay(place)
        return display.placeType ?? display.address
    }

    /// A walk to a ride ends at the stop it boards at.
    private func arrival(after index: Int) -> String? {
        guard index + 1 < trip.segments.count, trip.segments[index + 1].mode == "transit",
              let stop = details[index + 1].departureStop?.name else { return nil }
        return t("directions.arriveAtStop", ["stop": stop])
    }

    /// Where a leg takes you: the next stop, ride or vehicle on the timeline (`targetOf`, `legTitle`).
    private func legTitle(at index: Int) -> String {
        guard case .segment(let i) = entries[index] else { return "" }
        let segment = trip.segments[i]
        guard let verb = TripTimeline.verb(mode: segment.mode, sharedVehicleType: segment.sharedVehicleType) else { return segment.mode }
        let target: String? = {
            if let docked = details[i].shared?.toStationName { return docked }
            guard index + 1 < entries.count else { return nil }
            switch entries[index + 1] {
            case .placeStop(let stop): return stop.label
            case .pickup(_, _, let vehicle, _, _): return t("directions.leg.yourVehicle", ["vehicle": vehicle])
            case .waypoint(let stop, _, _): return stop.title
            case .segment(let next):
                return trip.segments[next].mode == "transit" ? details[next].departureStop?.name : details[next].startLabel
            }
        }()
        return target.map { t("directions.leg.to.\(verb)", ["place": $0]) } ?? t("directions.leg.plain.\(verb)")
    }
}

/// A stop on the rail: its icon on the line, then its name, detail and time.
private struct StopRow: View {
    let place: Place?
    let title: String
    let detail: String?
    let time: Date?
    let above: Color?
    let below: Color?

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            WaypointNode(place: place)
                .padding(.top, 4)
                .frame(width: TripRail.width)
            VStack(alignment: .leading, spacing: 2) {
                HStack(alignment: .firstTextBaseline) {
                    Text(verbatim: title).font(.body.weight(.semibold)).lineLimit(1)
                    Spacer(minLength: 8)
                    if let time { Text(verbatim: TripDisplay.clock(time)).font(.footnote.weight(.medium)).monospacedDigit() }
                }
                if let detail { Text(verbatim: detail).font(.subheadline).foregroundStyle(.secondary).lineLimit(1) }
            }
            .padding(.vertical, 6)
        }
        .frame(minHeight: 44, alignment: .top)
        .padding(.bottom, 8)
        .background(alignment: .leading) { RailBackground(above: above, below: below, nodeY: 18) }
    }
}

/// Something you do between legs: get on your bike, lock it up, park (`HandoffPill.vue`).
private struct HandoffRow: View {
    let systemImage: String
    let verb: String
    let label: String?
    let detail: String?
    let time: Date?
    let above: Color?
    let below: Color?

    var body: some View {
        HStack(alignment: .center, spacing: 10) {
            Circle()
                .fill(Color(.systemBackground))
                .strokeBorder(above ?? Color(.separator), lineWidth: 3)
                .frame(width: 16, height: 16)
                .frame(width: TripRail.width)
            HStack(spacing: 8) {
                Image(systemName: systemImage).font(.footnote).foregroundStyle(.secondary)
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: verb).font(.subheadline.weight(.semibold))
                    if let secondLine = [label, detail].compactMap({ $0?.nilIfEmpty }).joined(separator: " · ").nilIfEmpty {
                        Text(verbatim: secondLine).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Spacer(minLength: 8)
                if let time { Text(verbatim: TripDisplay.clock(time)).font(.footnote.weight(.medium)).monospacedDigit() }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(Color(.secondarySystemFill), in: .rect(cornerRadius: 12, style: .continuous))
        }
        .padding(.bottom, 12)
        .background(alignment: .leading) { RailBackground(above: above, below: below, nodeY: 22) }
    }
}
