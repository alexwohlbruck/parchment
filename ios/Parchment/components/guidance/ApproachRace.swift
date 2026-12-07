import SwiftUI

/// Walking to the stop (`TransitApproach.vue`, `ApproachRace.vue`): the departure and whether you'll make it, over a
/// timeline from 10 min early to 5 min late where your arrival rides the zones of spare time.
struct ApproachRace: View {
    let boarding: TransitBoarding
    let toStopSec: Double
    let runFactor: Double?
    let lineName: String?
    /// The runs after this one.
    var later: [RunChoice] = []
    var picking = false
    var onToggle: (() -> Void)?

    @Environment(\.locale) private var locale

    private static let minute = 60_000.0
    private static let earliest = 10 * minute
    private static let latest = -5 * minute
    private static let ticks = [10, 5, 0, -5].map { Double($0) * minute }

    var body: some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
            let nowMs = context.date.timeIntervalSince1970 * 1000
            let race = TripAdvice.approachRace(departAtMs: boarding.departureMs, nowMs: nowMs, toStopSec: toStopSec, runFactor: runFactor)
            VStack(alignment: .leading, spacing: 8) {
                Button { onToggle?() } label: {
                    HStack(spacing: 8) {
                        HStack(spacing: 0) {
                            Text(verbatim: "\(TransitStageText.departure(boarding.departureMs, nowMs: nowMs)) · \(boarding.stop)")
                            if let later = laterText(nowMs: nowMs) { Text(verbatim: ", \(later)").foregroundStyle(.secondary) }
                        }
                        .font(.subheadline.weight(.semibold)).monospacedDigit().lineLimit(1)
                        Spacer(minLength: 4)
                        let reach = reachWord(race, nowMs: nowMs)
                        Text(verbatim: reach.word).font(.subheadline.weight(.semibold)).foregroundStyle(reach.color)
                        if onToggle != nil {
                            Image(systemName: "chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
                                .rotationEffect(.degrees(picking ? 180 : 0))
                        }
                    }
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
                .disabled(onToggle == nil)
                bar(race, nowMs: nowMs)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .accessibilityElement(children: .ignore)
            .accessibilityAction(named: Text("guidance.transit.otherRuns")) { onToggle?() }
            .accessibilityLabel(Text(verbatim: t("directions.advice.race.label", [
                "walk": Int((race.walkMs / Self.minute).rounded()), "train": max(0, Int((race.departAtMs - nowMs) / Self.minute)),
                "line": lineName ?? "",
            ])))
        }
        .glassEffect(.regular, in: .rect(cornerRadius: 22))
    }

    /// "9m, Gold 14m": the runs after this one, naming a different line where it is one.
    private func laterText(nowMs: Double) -> String? {
        let text = later.map { choice in
            let other = !choice.candidate.line.isEmpty && choice.candidate.line != lineName ? "\(choice.candidate.line) " : ""
            return other + DurationFormat.compact(max(0, (choice.candidate.departureMs - nowMs) / 1000))
        }.joined(separator: ", ")
        return text.isEmpty ? nil : text
    }

    private func reachWord(_ race: TripAdvice.Race, nowMs: Double) -> (word: String, color: Color) {
        let state = TransitReachability.approach(boarding.departureMs, now: nowMs, remainingWalkSec: toStopSec, runFactor: runFactor)
        if let word = TripAdviceStatus.reachWord(state) { return (word.word, word.tone.color ?? .primary) }
        let early = TripAdvice.arrivalZone(race, nowMs: nowMs) == .calm
        return (t(early ? "guidance.transit.reach.early" : "guidance.transit.reach.ok"), Self.zoneColor(.leave))
    }

    /// Where a spare time sits along the track: the earliest arrival at the left.
    private static func at(_ spareMs: Double) -> Double {
        (earliest - min(earliest, max(latest, spareMs))) / (earliest - latest)
    }

    private func bar(_ race: TripAdvice.Race, nowMs: Double) -> some View {
        let spareMin = race.spareMs / Self.minute
        let text = race.spareMs < 0 ? t("directions.advice.status.short", ["minutes": max(1, Int((-spareMin).rounded(.up)))])
            : spareMin < 1 ? t("directions.advice.status.spareNone")
            : t("directions.advice.status.spare", ["minutes": Int(spareMin.rounded(.down))])
        let zones = TripAdvice.spareZones(race, nowMs: nowMs).reversed()
            .map { (kind: $0.kind, left: Self.at($0.toMs), right: Self.at($0.fromMs)) }
            .filter { $0.right > $0.left }
        let marker = Self.at(race.spareMs)
        return VStack(spacing: 4) {
            GeometryReader { geo in
                let w = geo.size.width
                Text(verbatim: text).font(.caption.weight(.semibold)).monospacedDigit().fixedSize()
                    .alignmentGuide(.leading) { d in -(w * marker) + d.width * marker }
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(height: 16)
            GeometryReader { geo in
                let w = geo.size.width
                ZStack(alignment: .leading) {
                    HStack(spacing: 0) {
                        ForEach(Array(zones.enumerated()), id: \.offset) { _, zone in
                            Self.zoneColor(zone.kind).frame(width: max(0, (zone.right - zone.left) * w))
                        }
                    }
                    .frame(height: 6)
                    .clipShape(.capsule)
                    Capsule().fill(.primary.opacity(0.7)).frame(width: 2, height: 14).offset(x: Self.at(0) * w - 1)
                    Circle().fill(Color.accentColor).frame(width: 14, height: 14)
                        .overlay { Circle().strokeBorder(.white, lineWidth: 2) }
                        .shadow(color: .black.opacity(0.2), radius: 1, y: 1)
                        .offset(x: marker * w - 7)
                        .animation(.smooth(duration: 0.7), value: marker)
                }
                .frame(height: 18)
            }
            .frame(height: 18)
            HStack(spacing: 0) {
                ForEach(Array(Self.ticks.enumerated()), id: \.offset) { index, spare in
                    if index > 0 { Spacer(minLength: 0) }
                    Text(verbatim: TripDisplay.clockCompact(Date(timeIntervalSince1970: (race.departAtMs - spare) / 1000), locale: locale))
                        .font(.caption2.weight(spare == 0 ? .semibold : .regular))
                        .foregroundStyle(spare == 0 ? .primary : .secondary)
                        .monospacedDigit()
                }
            }
        }
    }

    private static func zoneColor(_ kind: TripAdvice.RaceZoneKind) -> Color {
        switch kind {
        case .calm: Color(light: Color(uiColor: UIColor(hex: 0x2A9D8F)), dark: Color(uiColor: UIColor(hex: 0x5CC8B8)))
        case .leave: Color(light: Color(uiColor: UIColor(hex: 0x3F9B5A)), dark: Color(uiColor: UIColor(hex: 0x6FCF7F)))
        case .hurry: Color(light: Color(uiColor: UIColor(hex: 0xE0A100)), dark: Color(uiColor: UIColor(hex: 0xF5C542)))
        case .run: Color(light: Color(uiColor: UIColor(hex: 0xE86A1C)), dark: Color(uiColor: UIColor(hex: 0xFF8A3D)))
        case .tooFar: Color(light: Color(uiColor: UIColor(hex: 0xD93B3B)), dark: Color(uiColor: UIColor(hex: 0xFF5C5C)))
        }
    }
}
