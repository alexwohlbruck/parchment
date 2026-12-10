import ParchmentKit
import SwiftUI

/// `DepartureBoard.vue`: the runs around the planned one as countdown chips in a horizontal row, landing on the first
/// catchable one. The planned run is outlined in the line's colour; tapping another moves the trip onto it.
struct DepartureBoardView: View {
    let cards: [(DepartureBoard.Option, DepartureBoard.Card)]
    let leg: DepartureBoard.Leg
    var busy = false
    let onChoose: (Double) -> Void

    @State private var position: Double?
    @State private var landed = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 6) {
                ForEach(cards, id: \.0.ms) { run, card in chip(run, card) }
            }
            .scrollTargetLayout()
        }
        .scrollPosition(id: $position, anchor: .leading)
        .scrollIndicators(.hidden)
        .contentMargins(.horizontal, 16, for: .scrollContent)
        .padding(.horizontal, -16)
        .mask {
            HStack(spacing: 0) {
                LinearGradient(colors: [.clear, .black], startPoint: .leading, endPoint: .trailing).frame(width: 16)
                Color.black
                LinearGradient(colors: [.black, .clear], startPoint: .leading, endPoint: .trailing).frame(width: 16)
            }
            .padding(.horizontal, -16)
        }
        .opacity(busy ? 0.5 : 1)
        .allowsHitTesting(!busy)
        .onChange(of: cards.map(\.0.ms), initial: true) { land() }
    }

    /// The first comfortably catchable run at the leading edge, once; else the first still to come.
    private func land() {
        guard !landed, !cards.isEmpty else { return }
        landed = true
        let first = cards.first { !$0.1.departed && $0.1.state != .unreachable } ?? cards.first { !$0.1.departed }
        position = first?.0.ms
    }

    private func status(_ card: DepartureBoard.Card) -> (word: String?, tone: TripAdviceStatus.Tone) {
        if card.cancelled { return (t("directions.advice.short.cancelled"), .cancelled) }
        if card.departed { return (nil, .muted) }
        if card.mayNotRun { return (t("directions.advice.short.mayNotRun"), .doubt) }
        if let reach = TripAdviceStatus.reachWord(card.state) { return (reach.word, reach.tone) }
        return (nil, .plain)
    }

    private func chip(_ run: DepartureBoard.Option, _ card: DepartureBoard.Card) -> some View {
        let status = status(card)
        let route = run.route ?? leg.lineName.map { DepartureBoard.Route(shortName: $0, color: leg.lineColor, textColor: leg.lineTextColor, shape: leg.lineShape) }
        return Button { if !card.planned { onChoose(run.ms) } } label: {
            VStack(spacing: 6) {
                HStack(spacing: 3) {
                    if let route {
                        RouteBullet(label: route.shortName, color: route.color, textColor: route.textColor, shape: route.shape)
                            .opacity(card.isPast ? 0.45 : 1)
                    }
                    if run.realTime { LiveDot(active: !card.isPast) }
                    if let alert = card.alert { ServiceAlertBadge(alert: alert).opacity(card.isPast ? 0.45 : 1) }
                }
                .frame(height: 22)
                Text(verbatim: card.lead)
                    .font(.subheadline.weight(.semibold))
                    .strikethrough(card.cancelled)
                    .foregroundStyle(card.cancelled ? AnyShapeStyle(.tertiary)
                                     : card.departed ? AnyShapeStyle(.tertiary)
                                     : status.tone.color.map(AnyShapeStyle.init) ?? (card.arriving ? AnyShapeStyle(Theme.primary) : AnyShapeStyle(.primary)))
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                footnote(card, status: status)
                    .font(.caption2)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .monospacedDigit()
            .frame(width: 78)
            .padding(.vertical, 10)
            .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 12, style: .continuous))
            .overlay {
                if card.planned {
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(Color(css: leg.lineColor, fallback: Theme.primary), lineWidth: 2)
                }
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(verbatim: card.title))
        .accessibilityAddTraits(card.planned ? .isSelected : [])
    }

    @ViewBuilder
    private func footnote(_ card: DepartureBoard.Card, status: (word: String?, tone: TripAdviceStatus.Tone)) -> some View {
        if let word = status.word {
            Text(verbatim: word).fontWeight(.medium).foregroundStyle(status.tone.color ?? .secondary)
        } else if let scheduled = card.scheduled {
            HStack(spacing: 3) {
                Text(verbatim: scheduled).strikethrough().foregroundStyle(.tertiary)
                Text(verbatim: card.clock).foregroundStyle((card.delaySec ?? 0) > 0 ? Color.red : Color.cyan)
            }
        } else {
            Text(verbatim: card.clock).foregroundStyle(card.isPast ? .tertiary : .secondary)
        }
    }
}

/// A live prediction's pulsing dot; still under Reduce Motion.
struct LiveDot: View {
    var active = true

    @State private var dim = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Circle()
            .fill(.green)
            .frame(width: 6, height: 6)
            .opacity(active && dim ? 0.35 : 1)
            .onAppear {
                guard active, !reduceMotion else { return }
                withAnimation(.easeInOut(duration: 1).repeatForever(autoreverses: true)) { dim = true }
            }
            .accessibilityLabel(Text("place.transit.realTimeData"))
    }
}
