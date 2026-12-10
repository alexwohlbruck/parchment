import ParchmentKit
import SwiftUI

/// `AdviceStatusLine.vue`: what to do, as one line. Only the states that ask the rider to act take a colour.
struct AdviceStatusLine: View {
    let status: TripAdviceStatus.Status

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            if let word = status.word {
                HStack(spacing: 3) {
                    if status.kind == .missed || status.kind == .gone {
                        Image(systemName: "circle.slash").imageScale(.small)
                    }
                    Text(verbatim: word).fontWeight(.semibold)
                }
                .foregroundStyle(status.tone.color ?? .primary)
                .fixedSize()
            }
            if !status.details.isEmpty {
                Text(verbatim: status.details.joined(separator: " · ")).foregroundStyle(.secondary).lineLimit(1)
            }
        }
        .monospacedDigit()
        .contentTransition(.numericText())
        .animation(.smooth, value: status)
        .accessibilityElement(children: .combine)
    }
}

extension TripAdviceStatus.Tone {
    /// Hurry amber, run and a likely miss orange, a doubted timetable amber, cancelled red; calm reads in plain ink.
    var color: Color? {
        switch self {
        case .plain: nil
        case .hurry, .doubt: Color(light: PaletteHue.amber.shade(600), dark: PaletteHue.amber.shade(400))
        case .run, .miss: .orange
        case .muted: .secondary
        case .cancelled: .red
        }
    }
}

/// `CrossoverTip.vue`: another way that beats the best transit trip after a time, with that mode's icon in its colour.
struct CrossoverTip: View {
    let text: String
    let iconMode: String

    var body: some View {
        HStack(spacing: 8) {
            LucideGlyph(name: TravelModeIcons.modeIcon(iconMode), size: 14)
                .foregroundStyle(Color(css: TravelModeColors.color(iconMode)))
            Text(verbatim: text).font(.footnote).foregroundStyle(.secondary).monospacedDigit()
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 10, style: .continuous))
    }
}
