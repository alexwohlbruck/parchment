import ParchmentKit
import SwiftUI

/// The runs the rider could take instead (`RunPicker.vue`): how soon each leaves, or when it gets them there, and whether
/// they'll make it. The booked run is ticked.
struct RunPicker: View {
    let choices: [RunChoice]
    let loading: Bool
    let nowMs: Double
    let stopNames: [String: String]
    /// The booked line's colours, for runs the feed sends without their own.
    var line: (color: String?, textColor: String?) = (nil, nil)
    let onChoose: (RunChoice) -> Void

    @Environment(\.locale) private var locale

    private var byDoor: Bool { choices.contains { $0.exit != nil } }

    var body: some View {
        VStack(spacing: 0) {
            if choices.isEmpty {
                Text(loading ? "guidance.transit.loadingRuns" : "guidance.transit.noOtherRuns")
                    .font(.subheadline).foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            }
            ForEach(Array(choices.enumerated()), id: \.element.candidate.tripId) { i, choice in
                if i > 0 { Divider().padding(.leading, 44) }
                Button { onChoose(choice) } label: { row(choice) }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(choice.booked ? .isSelected : [])
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 4)
        .glassEffect(.regular, in: .rect(cornerRadius: 22))
    }

    private func row(_ choice: RunChoice) -> some View {
        HStack(spacing: 12) {
            RouteBullet(label: choice.candidate.line, color: choice.candidate.color ?? line.color,
                        textColor: choice.candidate.color == nil ? line.textColor : choice.candidate.textColor, size: .md)
                .fixedSize()
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: title(choice)).font(.body.weight(.medium)).monospacedDigit()
                    .foregroundStyle(choice.soonest ? Color.accentColor : .primary)
                Text(verbatim: detail(choice)).font(.footnote).monospacedDigit().foregroundStyle(.secondary).lineLimit(2)
            }
            Spacer(minLength: 8)
            let hint = hint(choice)
            Text(verbatim: hint.word).font(.footnote.weight(.medium)).foregroundStyle(hint.color).lineLimit(1).fixedSize()
            if choice.booked {
                Image(systemName: "checkmark").font(.subheadline.weight(.semibold)).foregroundStyle(Color.accentColor)
            }
        }
        .frame(minHeight: 52)
        .contentShape(.rect)
    }

    private func clock(_ ms: Double) -> String { TripDisplay.clock(Date(timeIntervalSince1970: ms / 1000), locale: locale) }

    private func lead(_ ms: Double) -> String { DurationFormat.compact(max(0, (ms - nowMs) / 1000)) }

    private func title(_ choice: RunChoice) -> String {
        if byDoor, let door = choice.doorMs { return t("guidance.transit.getThere", ["time": clock(door)]) }
        return lead(choice.candidate.departureMs)
    }

    private func detail(_ choice: RunChoice) -> String {
        var parts = [clock(choice.candidate.departureMs)]
        if let exit = choice.exit {
            parts.append(t("guidance.transit.offAtWalk", ["stop": stopNames[exit.stop] ?? "", "minutes": Int((exit.walkSec / 60).rounded())]))
        } else if let arrival = choice.arrivalMs, !byDoor {
            parts.append(t("guidance.transit.arrivesAt", ["time": clock(arrival)]))
        }
        return parts.joined(separator: " · ")
    }

    private func hint(_ choice: RunChoice) -> (word: String, color: Color) {
        if let word = TripAdviceStatus.reachWord(choice.reach) { return (word.word, word.tone.color ?? .primary) }
        return (t("directions.advice.status.spare", ["minutes": Int(choice.spareSec / 60)]), .secondary)
    }
}
