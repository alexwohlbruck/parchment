import ParchmentKit
import SwiftUI

/// A ride as planned (`TransitLegCard.vue`'s static parts): the line, its direction, where to get on and off with the
/// platform and time, the stops between, the agency, and the planner's alerts. Live times are 14c's.
struct TransitLegCard: View {
    let segment: TimelineSegment
    let detail: LegDetail
    let railAbove: Color?
    var index = 0
    var boarding: StationGuidance.BoardingPosition?
    var live: TripLiveContext?
    /// Live: stops reached on this ride, counting the boarding stop.
    var passed: Int?

    @State private var showsStops = false

    /// Stops already left behind fade.
    private func stopOpacity(_ index: Int) -> Double {
        if let passed, index < passed - 1 { 0.4 } else { 1 }
    }

    private var shortLine: Bool { (segment.lineName ?? "").count <= 3 }

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            node
                .padding(.top, 2)
                .frame(width: TripRail.width)
            VStack(alignment: .leading, spacing: 10) {
                header
                stopRow(detail.departureStop, action: t("directions.leg.getOn"), time: detail.departureStop?.departureTime ?? segment.startTime,
                        hint: boarding)
                    .timelineNodes([.stop(segment: index, index: 0)])
                    .opacity(stopOpacity(0))
                liveParts
                between
                stopRow(detail.arrivalStop, action: t("directions.leg.getOff"), time: detail.arrivalStop?.arrivalTime ?? segment.endTime)
                    .timelineNodes([.stop(segment: index, index: detail.intermediateStops.count + 1)])
                footer
                if legAlerts.isEmpty {
                    ForEach(Array(detail.alerts.enumerated()), id: \.offset) { _, alert in AlertRow(alert: alert) }
                }
            }
            .padding(.bottom, 16)
        }
        .background(alignment: .leading) { RailBackground(above: railAbove, below: TripRail.color(of: segment), nodeY: 16) }
        .onChange(of: passed != nil, initial: true) { _, live in
            if live { showsStops = true }
        }
    }

    @ViewBuilder
    private var node: some View {
        if shortLine, let line = segment.lineName {
            RouteBullet(label: line, color: segment.lineColor, textColor: segment.lineTextColor, shape: segment.lineShape, size: .md)
                .fixedSize()
                .frame(width: 28, height: 28)
        } else {
            SegmentIcon(segment: segment)
        }
    }

    private var header: some View {
        let direction = TripDisplay.rideDirection(directionLabel: segment.directionLabel, headsign: segment.headsign,
                                                  lineLongName: segment.lineLongName)
        return VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                if !shortLine, let line = segment.lineName {
                    RouteBullet(label: line, color: segment.lineColor, textColor: segment.lineTextColor, shape: segment.lineShape)
                }
                if detail.routeOptions.count > 1 {
                    ForEach(Array(detail.routeOptions.enumerated()), id: \.offset) { _, option in
                        if let name = option.shortName, name != segment.lineName {
                            RouteBullet(label: name, color: option.color, textColor: option.textColor, shape: option.shape)
                        }
                    }
                    Image(systemName: "arrow.right").font(.caption).foregroundStyle(.secondary)
                }
                if let label = direction.label {
                    Text(verbatim: label).font(.body.weight(.semibold)).lineLimit(2)
                }
                if segment.transitDetails?["realTimeData"]?.boolValue == true {
                    Spacer(minLength: 4)
                    RealtimeMark(delay: segment.transitDetails?["delay"]?.numberValue)
                }
            }
            let second = [direction.toward.map { t("directions.toward", ["headsign": $0]) },
                          detail.tripShortName.map { t("directions.trainNumber", ["number": $0]) }].compactMap { $0 }
            if !second.isEmpty {
                Text(verbatim: second.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary)
            }
        }
    }

    @ViewBuilder
    private func stopRow(_ stop: TransitStop?, action: String, time: Date, hint: StationGuidance.BoardingPosition? = nil) -> some View {
        if let stop {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: stop.name).font(.subheadline.weight(.semibold))
                    let platform = stop.platformCode.map { " · " + t("directions.leg.platform", ["code": $0]) } ?? ""
                    Text(verbatim: action + platform).font(.footnote).foregroundStyle(.secondary)
                    if let hint { BoardingHint(position: hint, color: segment.lineColor).padding(.top, 3) }
                }
                Spacer(minLength: 8)
                Text(verbatim: TripDisplay.clock(time)).font(.footnote.weight(.medium)).monospacedDigit()
                    .contentTransition(.numericText())
            }
        }
    }

    private var legAlerts: [ServiceAlert] { live.map { $0.alerts(index) } ?? [] }

    /// The feed's alerts on this ride, and its departure board when there's more than one run.
    @ViewBuilder
    private var liveParts: some View {
        if let live {
            if !legAlerts.isEmpty {
                ServiceAlerts(inEffect: legAlerts, upcoming: [], now: live.now)
            }
            let cards = live.cards(index)
            if cards.count > 1 {
                DepartureBoardView(cards: cards, leg: DepartureBoard.Leg(segment), busy: live.busy) { live.onChoose(index, $0) }
            }
        }
    }

    @ViewBuilder
    private var between: some View {
        let stops = detail.intermediateStops
        if !stops.isEmpty {
            VStack(alignment: .leading, spacing: 0) {
                Button { withAnimation(.smooth) { showsStops.toggle() } } label: {
                    HStack {
                        Text(verbatim: t("directions.leg.stops", ["n": stops.count], count: stops.count))
                        Text(verbatim: "· " + DurationFormat.long(segment.duration - (segment.waitSeconds ?? 0))).foregroundStyle(.secondary)
                        Spacer(minLength: 8)
                        Image(systemName: "chevron.down")
                            .font(.caption.weight(.semibold))
                            .rotationEffect(.degrees(showsStops ? 180 : 0))
                            .foregroundStyle(.secondary)
                    }
                    .font(.subheadline)
                    .frame(minHeight: 44)
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
                .accessibilityHint(Text(showsStops ? "general.collapse" : "general.expand"))
                .timelineNodes(showsStops ? [] : stops.indices.map { .stop(segment: index, index: $0 + 1) })
                if showsStops {
                    ForEach(Array(stops.enumerated()), id: \.offset) { k, stop in
                        HStack(spacing: 10) {
                            Circle().fill(TripRail.color(of: segment)).frame(width: 6, height: 6)
                            Text(verbatim: stop.name)
                                .font(passed == k + 1 ? .footnote.weight(.medium) : .footnote)
                                .foregroundStyle(passed == nil || passed == k + 1 ? .primary : .secondary)
                                .lineLimit(1)
                            Spacer(minLength: 8)
                            if let time = stop.arrivalTime {
                                Text(verbatim: TripDisplay.clock(time)).font(.footnote).foregroundStyle(.secondary).monospacedDigit()
                            }
                        }
                        .frame(minHeight: 28)
                        .timelineNodes([.stop(segment: index, index: k + 1)])
                        .opacity(stopOpacity(k + 1))
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var footer: some View {
        let parts = [detail.intermediateStops.isEmpty ? DurationFormat.long(segment.duration - (segment.waitSeconds ?? 0)) : nil,
                     detail.agencyName, detail.carryingVehicle ? t("directions.leg.bringBike") : nil].compactMap { $0 }
        if !parts.isEmpty {
            Text(verbatim: parts.joined(separator: " · ")).font(.footnote).foregroundStyle(.secondary)
        }
    }
}

/// An alert the planner attached to the ride, coloured by how serious it is.
private struct AlertRow: View {
    let alert: TransitAlert

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            if let header = alert.headerText {
                Label(header, systemImage: "exclamationmark.triangle.fill").font(.footnote.weight(.semibold)).foregroundStyle(tint)
            }
            if let description = alert.descriptionText {
                Text(verbatim: description).font(.footnote).foregroundStyle(.secondary).lineLimit(3)
            }
        }
    }

    private var tint: Color {
        switch alert.severity?.lowercased() {
        case "severe": .red
        case "warning": .orange
        default: .secondary
        }
    }
}
