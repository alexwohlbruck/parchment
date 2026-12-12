import ParchmentKit
import SwiftUI

/// The trips, as `TripSections.vue`: the timeline or the list, in headed sections by trip type when grouping is on and
/// at least two types are present.
struct TripResults: View {
    let response: TripsResponse
    let view: TripView
    let grouped: Bool
    /// Each trip's advice line, by id (14c).
    var advice: [String: TripAdviceStatus.Status] = [:]
    let onOpen: (TripOption) -> Void
    /// Opens a trip in a window of its own, to compare it beside this one.
    var onOpenInWindow: ((TripOption) -> Void)?

    @State private var viewport: CGFloat = 0
    @State private var scrollX: CGFloat = 0
    @Environment(\.pageSurface) private var surface

    private static let column: CGFloat = 64
    private static let inset: CGFloat = 16
    private static let labelFont = UIFont.monospacedDigitSystemFont(ofSize: 10, weight: .regular)
    private static func labelWidth(_ text: String) -> Double { (text as NSString).size(withAttributes: [.font: labelFont]).width }

    var body: some View {
        let sections = sections
        Group {
            switch view {
            // The timeline's columns are cut from the measured width, so it waits for one.
            case .timeline where viewport > 0: timeline(sections)
            case .timeline: Color.clear.frame(height: 1)
            case .list: list(sections)
            }
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { viewport = $0 }
    }

    private var sections: [TripGroup<TripOption>] {
        let ranked = TripDisplay.byRank(response.trips, rank: \.rank)
        guard grouped else { return [TripGroup(key: "", trips: ranked)] }
        let groups = TripType.groups(ranked, rank: \.rank, segments: \.typeSegments)
        return groups.count >= 2 ? groups : [TripGroup(key: "", trips: ranked)]
    }

    private func header(_ key: String) -> some View {
        Text(t("directions.tripTypes." + key))
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(.secondary)
            .padding(.horizontal, Self.inset)
            .frame(maxWidth: .infinity, minHeight: 32, alignment: .leading)
            .background(Color(.secondarySystemBackground))
            .accessibilityAddTraits(.isHeader)
    }

    // MARK: List

    private func list(_ sections: [TripGroup<TripOption>]) -> some View {
        LazyVStack(spacing: 0) {
            ForEach(Array(sections.enumerated()), id: \.offset) { _, section in
                if !section.key.isEmpty { header(section.key) }
                ForEach(Array(section.trips.enumerated()), id: \.element.id) { index, trip in
                    Button { onOpen(trip) } label: {
                        TripListRow(trip: trip, showsType: section.key.isEmpty, advice: advice[trip.id])
                    }
                    .buttonStyle(PressedRowStyle())
                    .modifier(TripWindowMenu(trip: trip, open: onOpenInWindow))
                    .tripEntrance(index: index)
                    Divider().padding(.leading, Self.inset)
                }
            }
        }
    }

    // MARK: Timeline

    private func timeline(_ sections: [TripGroup<TripOption>]) -> some View {
        let barWidth = max(viewport - Self.column - Self.inset * 2, 1)
        let trips = response.trips
        let scale = TripTimeAxis.scale(
            segmentTimes: trips.flatMap { $0.segments.flatMap { [$0.startTime, $0.endTime] } },
            tripMinutes: trips.map { $0.totalDuration / 60 },
            earliest: response.earliestStart, latest: response.latestEnd, barWidth: Double(barWidth)
        )
        let content = CGFloat(scale.contentWidth)
        return ScrollView(.horizontal) {
            VStack(alignment: .leading, spacing: 0) {
                axis(scale, barWidth: barWidth, content: content)
                ForEach(Array(sections.enumerated()), id: \.offset) { _, section in
                    if !section.key.isEmpty { header(section.key).frame(width: viewport).offset(x: scrollX) }
                    ForEach(Array(section.trips.enumerated()), id: \.element.id) { index, trip in
                        Button { onOpen(trip) } label: {
                            scheduleRow(trip, scale: scale, barWidth: barWidth, content: content, showsType: section.key.isEmpty)
                        }
                        .buttonStyle(PressedRowStyle())
                        .modifier(TripWindowMenu(trip: trip, open: onOpenInWindow))
                        .tripEntrance(index: index)
                        Divider().frame(width: viewport - Self.inset).offset(x: scrollX + Self.inset)
                    }
                }
            }
            .frame(width: Self.column + Self.inset * 2 + content, alignment: .leading)
        }
        .scrollIndicators(.never)
        .onScrollGeometryChange(for: CGFloat.self) { $0.contentOffset.x } action: { _, x in scrollX = max(0, x) }
    }

    private func axis(_ scale: TimelineScale, barWidth: CGFloat, content: CGFloat) -> some View {
        let ticks = TripTimeAxis.ticks(start: scale.start, visibleMinutes: scale.visibleMinutes, pxPerMinute: scale.pxPerMinute,
                                       intervals: TripTimeAxis.intervals(forMinutes: Double(barWidth) / scale.pxPerMinute))
        return HStack(spacing: 0) {
            Rectangle().fill(surface).frame(width: Self.column + Self.inset * 1.5).offset(x: scrollX).zIndex(1)
            ZStack(alignment: .topLeading) {
                ForEach(Array(ticks.enumerated()), id: \.offset) { _, tick in
                    Rectangle().fill(.secondary.opacity(0.5)).frame(width: 1, height: tick.isLabel ? 8 : 6)
                        .offset(x: CGFloat(tick.position))
                }
                ForEach(Array(TripTimeAxis.fittingLabels(ticks, width: Self.labelWidth).enumerated()), id: \.offset) { _, tick in
                    Text(verbatim: tick.time).font(Font(Self.labelFont)).foregroundStyle(.secondary).fixedSize()
                        .offset(x: max(0, CGFloat(tick.position - TripTimeAxis.labelLead)), y: 10)
                }
            }
            .frame(width: content, height: 28, alignment: .topLeading)
            .padding(.leading, Self.inset / 2)
        }
        .frame(height: 28)
        .overlay(alignment: .bottom) { Divider().frame(width: viewport).offset(x: scrollX) }
        .accessibilityHidden(true)
    }

    private func scheduleRow(_ trip: TripOption, scale: TimelineScale, barWidth: CGFloat, content: CGFloat, showsType: Bool) -> some View {
        HStack(alignment: .top, spacing: 0) {
            VStack(alignment: .trailing, spacing: 1) {
                DurationText(seconds: trip.totalDuration, valueFont: .system(size: 16, weight: .semibold), unitFont: .system(size: 11))
                Text(verbatim: TripDisplay.clock(trip.endTime)).scaledFont(10, relativeTo: .caption2).foregroundStyle(.secondary)
                Text(verbatim: DistanceFormat.format(meters: trip.totalDistance, units: AppStore.shared.unitSystem))
                    .scaledFont(10, relativeTo: .caption2).foregroundStyle(.secondary)
            }
            .lineLimit(1)
            .frame(width: Self.column, alignment: .trailing)
            .padding(.leading, Self.inset)
            .padding(.trailing, Self.inset / 2)
            .frame(maxHeight: .infinity, alignment: .top)
            .background(surface)
            .offset(x: scrollX)
            .zIndex(1)
            VStack(alignment: .leading, spacing: 4) {
                TripBar(trip: trip, start: CGFloat(scale.x(trip.startTime)), end: CGFloat(scale.x(trip.endTime)))
                    .frame(width: content)
                VStack(alignment: .leading, spacing: 2) {
                    TripMeta(trip: trip, showsType: showsType)
                    if let status = advice[trip.id] { AdviceStatusLine(status: status).font(.footnote) }
                }
                .frame(width: barWidth, alignment: .leading)
                .offset(x: scrollX)
            }
        }
        .padding(.vertical, 12)
        .contentShape(.rect)
        .accessibilityElement(children: .combine)
    }
}

/// A trip in the list, as `TripListRow.vue`: the duration and time range, the leg chips, and the row text.
struct TripListRow: View {
    let trip: TripOption
    var showsType = true
    var advice: TripAdviceStatus.Status?

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                DurationText(seconds: trip.totalDuration, valueFont: .system(size: 18, weight: .semibold), unitFont: .system(size: 12))
                Spacer()
                Text(verbatim: TripDisplay.timeRange(trip.startTime, trip.endTime))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .monospacedDigit()
            }
            TripLegChips(chips: TripChips.chips(trip.chipSegments))
            TripMeta(trip: trip, showsDistance: true, showsType: showsType)
            if let advice { AdviceStatusLine(status: advice).font(.subheadline) }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .contentShape(.rect)
        .accessibilityElement(children: .combine)
    }
}

/// "walk 5 › B45 › walk 2", as `TripLegChips.vue`.
struct TripLegChips: View {
    let chips: [TripChip]

    var body: some View {
        HStack(spacing: 4) {
            ForEach(Array(chips.enumerated()), id: \.offset) { index, chip in
                if index > 0 {
                    Image(systemName: "chevron.right").font(.caption2.weight(.semibold)).foregroundStyle(.tertiary)
                }
                switch chip {
                case .walk(let minutes):
                    leg(icon: "Footprints", mode: "walking", minutes: minutes)
                case .vehicle(let mode, let minutes):
                    leg(icon: TravelModeIcons.modeIcon(mode), mode: mode, minutes: minutes)
                case .transit(let label, let routeType, let color, let textColor, let shape):
                    HStack(spacing: 3) {
                        LucideGlyph(name: TravelModeIcons.segmentIcon(mode: "transit", routeType: routeType), size: 13)
                            .foregroundStyle(Color(css: color, fallback: Color(css: TravelModeColors.color("transit"))))
                        if let label { RouteBullet(label: label, color: color, textColor: textColor, shape: shape) }
                    }
                }
            }
        }
        .lineLimit(1)
    }

    private func leg(icon: String, mode: String, minutes: Int) -> some View {
        HStack(spacing: 2) {
            LucideGlyph(name: icon, size: 13).foregroundStyle(Color(css: TravelModeColors.color(mode)))
            Text(minutes, format: .number).font(.caption.weight(.medium)).monospacedDigit()
        }
    }
}

private struct TripEntrance: ViewModifier {
    let index: Int
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shown = false

    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown || reduceMotion ? 0 : 10)
            .onAppear {
                let delay = reduceMotion ? 0 : 0.045 * Double(min(index, 8))
                withAnimation(.easeOut(duration: 0.4).delay(delay)) { shown = true }
            }
    }
}

extension View {
    /// Rows fade and lift in one after another, as `TripSections.vue` staggers them; Reduce Motion fades only.
    func tripEntrance(index: Int) -> some View {
        modifier(TripEntrance(index: index))
    }
}

/// A trip row's "Open in new window" and ⌘-click, where the device has windows.
private struct TripWindowMenu: ViewModifier {
    let trip: TripOption
    let open: ((TripOption) -> Void)?

    func body(content: Content) -> some View {
        if WindowOpener.isAvailable, let open {
            content
                .gesture(CommandClick { open(trip) })
                .contextMenu {
                    Button("general.openInNewWindow", systemImage: "macwindow.badge.plus") { open(trip) }
                }
        } else {
            content
        }
    }
}
