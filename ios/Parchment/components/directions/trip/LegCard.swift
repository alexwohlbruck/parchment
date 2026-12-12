import ParchmentKit
import SwiftUI

/// A walking, cycling, driving or shared leg (`LegCard.vue`): where it goes and how long it moves, its context, wait,
/// shared vehicle, heads-ups, and its streets and turns folded away. Turns read as Maps' route steps: the arrow, the
/// distance in bold, then the instruction.
struct LegCard: View {
    let segment: TimelineSegment
    let index: Int
    let detail: LegDetail
    let title: String
    let context: TripTimelineContext
    let railAbove: Color?
    /// A walk to a transit stop ends at the stop rather than at an arrival.
    var arrival: String?
    /// The trip's station guidance, for the entrance and walks through a station this walk leads to or from.
    var guidance: [StationGuidance.Segment] = []

    @State private var showsTurns = Self.launchShowsTurns
    @Environment(\.locale) private var locale
    @Environment(\.openURL) private var openURL

    private static var launchShowsTurns: Bool {
        #if DEBUG
        LaunchOptions.expand?.split(separator: ",").contains("turns") == true
        #else
        false
        #endif
    }

    private var cycling: Bool { segment.mode == "cycling" || segment.mode == "biking" }
    private var open: Bool { context.openLegs.contains(index) }
    private var stretches: [Stretch] {
        LegStretches.stretches(mode: segment.mode, instructions: detail.instructions, edges: detail.edges)
    }
    /// Live: metres into this leg, when the traveller is on it.
    private var progress: Double? {
        context.progress.flatMap { $0.current == index ? $0.offset : nil }
    }

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            SegmentIcon(segment: segment)
                .timelineNodes([.at(segment: index, offset: 0)])
                .padding(.top, 2)
                .frame(width: TripRail.width)
            VStack(alignment: .leading, spacing: 8) {
                header
                stationRows
                if TripDisplay.waitMinutes(segment.waitSeconds) > 0 {
                    Label(t("directions.leg.wait", ["minutes": TripDisplay.waitMinutes(segment.waitSeconds)]), systemImage: "clock")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                if let shared = detail.shared { SharedBox(shared: shared, vehicle: segment.sharedVehicleType) }
                headsUp
                fold
                counts
            }
            .padding(.bottom, 16)
        }
        .background(alignment: .leading) { RailBackground(above: railAbove, below: TripRail.color(of: segment), nodeY: 16) }
    }

    /// `entrancePhrase` and the station walks belonging with this walk.
    @ViewBuilder
    private var stationRows: some View {
        let entrance = guidance.indices.contains(index) ? guidance[index].stationEntrance : nil
        if let phrase = StationGuidance.entrancePhrase(entrance) {
            Label(phrase, systemImage: entrance?.accessType == "elevator" ? "figure.roll"
                  : entrance?.role == "exit" ? "rectangle.portrait.and.arrow.right" : "arrow.right.to.line")
                .font(.footnote)
                .foregroundStyle(.secondary)
        }
        if !guidance.isEmpty { StationGuidanceRows(segments: guidance, index: index) }
    }

    private func distance(_ meters: Double) -> String {
        DistanceFormat.format(meters: meters, units: AppStore.shared.unitSystem, locale: locale)
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline) {
                Text(verbatim: title).font(.body.weight(.semibold))
                Spacer(minLength: 8)
                Text(verbatim: DurationFormat.long(TripDisplay.movingDuration(duration: segment.duration, waitSeconds: segment.waitSeconds)))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .monospacedDigit()
            }
            if let line = contextLine { line.font(.subheadline).foregroundStyle(.secondary) }
        }
    }

    /// The vehicle, how comfortable a ride is, and the climb, dot-separated.
    private var contextLine: Text? {
        var parts: [Text] = []
        if let vehicle = detail.vehicleName { parts.append(Text(verbatim: vehicle)) }
        if cycling, let share = LegStretches.comfortableShare(detail.edges) {
            parts.append(Text(verbatim: t("directions.leg.comfortable", ["pct": Int((share * 100).rounded())])))
        }
        if segment.mode != "driving", let gain = detail.totalElevationGain, gain >= 10 {
            parts.append(Text("\(Image(systemName: "chart.line.uptrend.xyaxis")) \(distance(gain))"))
        }
        guard let first = parts.first else { return nil }
        return parts.dropFirst().reduce(first) { Text("\($0) · \($1)") }
    }

    @ViewBuilder
    private var headsUp: some View {
        let chips = LegHeadsUp.headsUp(mode: segment.mode, detail.hazards).prefix(2)
        if !chips.isEmpty {
            FlowLayout(spacing: 6) {
                ForEach(chips, id: \.kind) { chip in
                    let text = (chip.count > 1 ? "\(chip.count)× " : "") + t("guidance.hazards.\(chip.kind)")
                        + " · " + t("directions.leg.hazardAt", ["distance": distance(chip.at)])
                    HStack(spacing: 4) {
                        Image(systemName: "exclamationmark.triangle.fill")
                        Text(verbatim: text).lineLimit(1)
                    }
                    .font(.footnote.weight(.medium))
                    .fixedSize()
                    .foregroundStyle(chip.severity == "low" ? AnyShapeStyle(.secondary) : AnyShapeStyle(Color.orange))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(Color(.secondarySystemFill), in: .capsule)
                }
            }
        }
    }

    // MARK: Streets and turns

    private var foldable: Bool {
        segment.distance >= 150 && (stretches.count > 1 || detail.instructions.count > 2)
    }

    /// The fold's label: what's left while on it, the leg's length when open, else the streets it takes.
    private var foldLabel: String {
        if let progress { return t("directions.leg.left", ["distance": distance(max(0, segment.distance - progress))]) }
        return via ?? distance(segment.distance)
    }

    /// The two longest named stretches, in route order.
    private var via: String? {
        let named = stretches.filter { $0.name != nil }.sorted { ($0.to - $0.from) > ($1.to - $1.from) }.prefix(2)
        let names = stretches.filter { s in named.contains(s) }.compactMap(\.name)
        guard !names.isEmpty else { return nil }
        let list = names.formatted(.list(type: .and).locale(locale))
        return t("directions.leg.via", ["streets": list])
    }

    @ViewBuilder
    private var fold: some View {
        if foldable {
            VStack(alignment: .leading, spacing: 0) {
                Button { withAnimation(.smooth) { context.onToggleLeg(index) } } label: {
                    HStack {
                        Text(verbatim: foldLabel)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                        Spacer(minLength: 8)
                        Image(systemName: "chevron.down")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                            .rotationEffect(.degrees(open ? 180 : 0))
                            .frame(width: 24, height: 24)
                            .background(Color(.tertiarySystemFill), in: .circle)
                    }
                    .frame(minHeight: 44)
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
                .accessibilityHint(Text(open ? "general.collapse" : "general.expand"))
                if open {
                    stretchList
                    turnsToggle
                    if showsTurns { turnList }
                }
            }
            .padding(.horizontal, 12)
            .cardBackground(Color(.secondarySystemBackground), in: .rect(cornerRadius: 12, style: .continuous))
        } else if !detail.instructions.isEmpty {
            turnList
        }
    }

    private var stretchList: some View {
        let all = stretches
        let current = progress.map { LegStretches.at(all, offset: $0) } ?? -1
        return VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(all.enumerated()), id: \.offset) { si, stretch in
                StretchRow(stretch: stretch, mode: segment.mode, length: distance(stretch.to - stretch.from),
                           node: .at(segment: index, offset: stretch.from), rail: TripRail.color(of: segment),
                           share: si == current ? progress.map { min(1, ($0 - stretch.from) / max(stretch.to - stretch.from, 1)) } : nil)
                    .opacity(si < current ? 0.4 : 1)
                Divider()
            }
        }
    }

    private var turnsToggle: some View {
        Button { withAnimation(.smooth) { showsTurns.toggle() } } label: {
            Text(verbatim: showsTurns ? t("directions.leg.hideTurns")
                : t("directions.leg.allTurns", ["n": detail.instructions.count], count: detail.instructions.count))
                .font(.subheadline.weight(.medium))
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .foregroundStyle(.tint)
    }

    private var turnList: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(detail.instructions.enumerated()), id: \.offset) { i, instruction in
                TurnRow(instruction: arrival.flatMap { i == detail.instructions.count - 1 && instruction.type == "destination" ? withText(instruction, $0) : nil } ?? instruction,
                        distance: instruction.distance > 0 ? distance(instruction.distance) : nil,
                        highlighted: context.highlighted == InstructionKey(segment: index, instruction: i)) { pressed in
                    guard instruction.coordinate != nil else { return }
                    context.onHighlight(pressed ? InstructionKey(segment: index, instruction: i) : nil)
                }
                if i < detail.instructions.count - 1 { Divider().padding(.leading, 40) }
            }
        }
    }

    private func withText(_ instruction: RouteInstruction, _ text: String) -> RouteInstruction {
        var copy = instruction
        copy.text = text
        return copy
    }

    @ViewBuilder
    private var counts: some View {
        if context.premium {
            let counted = ["walking": ["crosswalk", "traffic_signals"], "cycling": ["traffic_signals", "stop", "crosswalk"],
                           "driving": ["traffic_signals"]][cycling ? "cycling" : segment.mode] ?? []
            let parts = LegHeadsUp.counts(detail.hazards, kinds: counted).map { t("guidance.hazardCounts.\($0.kind)", count: $0.count) }
            if !parts.isEmpty {
                Text(verbatim: parts.joined(separator: " · ")).font(.footnote).foregroundStyle(.secondary)
            }
        }
    }
}

/// One street of a leg: its name, length, surface or climb, and the turns off it.
private struct StretchRow: View {
    let stretch: Stretch
    let mode: String
    let length: String
    let node: TimelineNode
    let rail: Color
    /// Live: how far along this stretch the traveller is, 0–1, when they're on it.
    let share: Double?

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Circle()
                .fill(stretch.quality.map { Color(css: $0.color) } ?? Color.secondary.opacity(0.5))
                .frame(width: 8, height: 8)
                .timelineNodes([node])
                .padding(.top, 6)
            VStack(alignment: .leading, spacing: 2) {
                HStack(alignment: .firstTextBaseline) {
                    Text(verbatim: stretch.name ?? t("directions.leg.unnamed.\(stretch.surface.rawValue)"))
                        .font(.subheadline.weight(share != nil ? .semibold : .medium))
                        .lineLimit(2)
                    Spacer(minLength: 8)
                    Text(verbatim: length).font(.footnote).foregroundStyle(.secondary).monospacedDigit()
                }
                if let tags = tags { Text(verbatim: tags).font(.footnote).foregroundStyle(.secondary) }
                if let share {
                    Capsule()
                        .fill(Color.primary.opacity(0.1))
                        .frame(height: 3)
                        .overlay(alignment: .leading) {
                            GeometryReader { proxy in Capsule().fill(rail).frame(width: proxy.size.width * share) }
                        }
                        .padding(.top, 4)
                        .accessibilityHidden(true)
                }
                ForEach(Array(stretch.exits.prefix(2).enumerated()), id: \.offset) { _, exit in
                    HStack(spacing: 6) {
                        ManeuverIconView(kind: ManeuverKind(type: exit.type, modifier: exit.modifier), exit: exit.exitNumber, size: 14)
                        Text(verbatim: exit.text).font(.footnote).lineLimit(2)
                    }
                    .foregroundStyle(.secondary)
                }
            }
        }
        .padding(.vertical, 10)
        .padding(.horizontal, share != nil ? 8 : 0)
        .background(share != nil ? Color(.tertiarySystemFill) : .clear, in: .rect(cornerRadius: 10, style: .continuous))
        .padding(.horizontal, share != nil ? -8 : 0)
    }

    private var tags: String? {
        var parts: [String] = []
        switch mode {
        case "walking": parts.append(t(stretch.surface == .steps ? "directions.leg.surface.steps" : "directions.leg.surface.sidewalk"))
        case "cycling", "biking": if stretch.surface != .unknown { parts.append(t("directions.leg.surface.\(stretch.surface.rawValue)")) }
        default: break
        }
        if let climb = stretch.climb { parts.append(t("directions.leg.climb", ["pct": climb])) }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}

/// A turn as a Maps route step; holding it grows its point on the map, the touch form of the web's hover.
private struct TurnRow: View {
    let instruction: RouteInstruction
    let distance: String?
    let highlighted: Bool
    let onPress: (Bool) -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            ManeuverIconView(kind: ManeuverKind(type: instruction.type, modifier: instruction.modifier), exit: instruction.exitNumber)
                .foregroundStyle(highlighted ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
                .padding(.top, 2)
            VStack(alignment: .leading, spacing: 1) {
                if let distance { Text(verbatim: distance).font(.subheadline.weight(.semibold)).monospacedDigit() }
                Text(verbatim: instruction.text).font(.subheadline).foregroundStyle(distance == nil ? .primary : .secondary)
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 10)
        .frame(minHeight: 44)
        .contentShape(.rect)
        .onLongPressGesture(minimumDuration: 0.15, perform: {}, onPressingChanged: onPress)
    }
}

/// The shared bike or scooter: where to pick it up and drop it off, what's there, the fare, and the provider's app.
private struct SharedBox: View {
    let shared: SharedMobility
    let vehicle: String?

    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let from = shared.stationName {
                Text(verbatim: [from, shared.toStationName].compactMap { $0 }.joined(separator: " → ")).font(.subheadline.weight(.semibold))
            }
            Text(verbatim: provider).font(.footnote).foregroundStyle(.secondary)
            if let available = shared.availableVehicles {
                let key = vehicle == "scooter" ? "directions.leg.available.scooter" : "directions.leg.available.bike"
                Text(verbatim: t(key, ["n": available], count: available)).font(.footnote).foregroundStyle(.secondary)
            }
            if let pricing = shared.pricing {
                Text(verbatim: "\(TripDisplay.rentalFare(pricing)) · \(TripDisplay.fareBreakdown(pricing))").font(.footnote).foregroundStyle(.secondary)
            }
            if let link = shared.unlockUri.flatMap(SafeHref.url) {
                Button(t("directions.leg.unlockIn", ["provider": shared.provider])) { openURL(link) }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                    .padding(.top, 2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .cardBackground(Color(.secondarySystemBackground), in: .rect(cornerRadius: 12, style: .continuous))
    }

    private var provider: String {
        shared.propulsionType == "electric_assist"
            ? "\(shared.provider) · \(t("directions.leg.eBike"))" : shared.provider
    }
}
