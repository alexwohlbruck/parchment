import ParchmentKit
import SwiftUI

/// `StationGuidanceRows.vue`: how a change is made and the walks through the station belonging with a segment.
struct StationGuidanceRows: View {
    let segments: [StationGuidance.Segment]
    let index: Int

    var body: some View {
        let transfer = StationGuidance.transfer(segments, at: index)
        let walks = StationGuidance.walks(segments, at: index).filter { placed in
            placed.kind != .transfer || StationGuidance.signText(segments, placed) != nil || (!placed.walk.estimate && !placed.walk.steps.isEmpty)
        }
        if transfer != nil || !walks.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                if let transfer { TransferChip(transfer: transfer) }
                ForEach(Array(walks.enumerated()), id: \.offset) { _, placed in
                    StationWalkSteps(walk: placed.walk, sign: StationGuidance.signText(segments, placed),
                                     spot: StationGuidance.platformSpot(segments, kind: placed.kind, ride: placed.ride),
                                     timed: placed.kind != .transfer)
                }
            }
        }
    }
}

/// `TransferChip.vue`: the kind of change, then its time and how it's made.
struct TransferChip: View {
    let transfer: StationGuidance.Transfer

    var body: some View {
        let summary = StationGuidance.transferParts(transfer)
        HStack(spacing: 5) {
            Image(systemName: "arrow.left.arrow.right").imageScale(.small)
            Text(verbatim: summary.kind).fontWeight(.medium).foregroundStyle(.primary)
            ForEach(summary.parts, id: \.self) { Text(verbatim: "· \($0)").lineLimit(1) }
        }
        .font(.caption)
        .monospacedDigit()
        .foregroundStyle(.secondary)
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(Color(.tertiarySystemFill), in: .capsule)
        .accessibilityElement(children: .combine)
        .modifier(EstimateHint(estimated: StationGuidance.isEstimate(transfer)))
    }
}

/// `title` on the web: the pointer's tooltip, and spoken after the chip.
private struct EstimateHint: ViewModifier {
    let estimated: Bool

    func body(content: Content) -> some View {
        if estimated {
            content.help("directions.station.estimated").accessibilityHint("directions.station.estimated")
        } else {
            content
        }
    }
}

/// `StationWalkSteps.vue`: a walk inside a station, its steps behind a disclosure, else the signs to follow.
struct StationWalkSteps: View {
    let walk: StationGuidance.Walk
    var sign: String?
    var spot: String?
    var timed = true

    @State private var open = false

    private var steps: [StationGuidance.Step] { walk.estimate ? [] : walk.steps }
    private var time: String { (walk.estimate ? "≈ " : "") + DurationFormat.short(walk.seconds) }

    var body: some View {
        Group {
            if steps.isEmpty, let sign {
                Label { Text(verbatim: sign + (timed ? " · \(time)" : "")) } icon: { Image(systemName: "signpost.right") }
            } else if steps.isEmpty {
                Text(verbatim: t("directions.station.insideStation") + " · " + time).foregroundStyle(.secondary)
            } else {
                DisclosureGroup(isExpanded: $open.animation(.smooth)) {
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(Array(steps.enumerated()), id: \.offset) { i, step in row(step, i) }
                    }
                    .padding(.top, 6)
                } label: {
                    Text(verbatim: [t("directions.station.insideStation"), t("directions.station.steps", ["n": steps.count], count: steps.count)]
                        .joined(separator: " · ") + (timed ? " · \(time)" : ""))
                        .foregroundStyle(.secondary)
                }
                .tint(.secondary)
            }
        }
        .font(.footnote)
        .monospacedDigit()
    }

    private func row(_ step: StationGuidance.Step, _ i: Int) -> some View {
        let landmark = step.landmark.flatMap { step.instruction.contains($0) ? nil : $0 }
        let note = [StationGuidance.levelChangeText(step.levelChange), landmark].compactMap { $0 }.joined(separator: " · ")
        return HStack(alignment: .firstTextBaseline, spacing: 8) {
            Image(systemName: Self.symbol(step)).foregroundStyle(.secondary).frame(width: 16)
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: StationGuidance.stepText(steps, i, spot: spot))
                if !note.isEmpty { Text(verbatim: note).font(.caption).foregroundStyle(.secondary) }
            }
            Spacer(minLength: 8)
            if step.duration >= 1 { Text(verbatim: DurationFormat.short(step.duration)).font(.caption).foregroundStyle(.secondary) }
        }
    }

    /// `stationStepIcon` as SF Symbols.
    static func symbol(_ step: StationGuidance.Step) -> String {
        let down = (step.levelChange ?? 0) < 0
        switch step.type {
        case "stairs": return down ? "chevron.down.2" : "chevron.up.2"
        case "escalator": return down ? "arrow.down.right" : "arrow.up.right"
        case "elevator": return "arrow.up.arrow.down"
        case "fare_gate": return "ticket"
        case "enter": return "arrow.right.to.line"
        case "exit": return "arrow.left.to.line"
        case "platform": return "tram.fill.tunnel"
        case "board": return "tram.fill"
        default: return "figure.walk"
        }
    }
}

/// `BoardingHint.vue`: five cars with the one to board highlighted, where to stand and why.
struct BoardingHint: View {
    let position: StationGuidance.BoardingPosition
    var color: String?

    private static let cars = 5

    var body: some View {
        let text = StationGuidance.boardingText(position)
        let car = StationGuidance.car(position, cars: Self.cars)
        HStack(spacing: 8) {
            HStack(spacing: 1) {
                ForEach(0..<Self.cars, id: \.self) { i in
                    RoundedRectangle(cornerRadius: 1.5)
                        .fill(i == car ? Color(css: color, fallback: .primary) : Color.secondary.opacity(0.3))
                        .frame(width: 6, height: 6)
                }
                Image(systemName: "arrowtriangle.right.fill").font(.system(size: 5)).foregroundStyle(.secondary)
            }
            .accessibilityHidden(true)
            (Text(verbatim: text.headline).fontWeight(.medium).foregroundStyle(.primary) + Text(verbatim: " · \(text.detail)"))
                .foregroundStyle(.secondary)
        }
        .font(.caption)
    }
}
