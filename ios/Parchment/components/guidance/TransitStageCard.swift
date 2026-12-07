import SwiftUI

/// The transit stage in the banner's place (`TransitStageCard.vue`): the line and where it's heading, the countdown
/// or when to get off large, and what's next. Missing the vehicle or the stop turns it amber with a way on.
struct TransitStageCard: View {
    let stage: TransitStage
    let segment: TransitSegmentInput?
    let after: AfterRide?
    let onAnotherWay: () -> Void

    @Environment(\.locale) private var locale

    var body: some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
            let nowMs = context.date.timeIntervalSince1970 * 1000
            VStack(alignment: .leading, spacing: 8) {
                if stage.boarding != nil && !isMissed || stage.ride != nil { lineRow }
                content(nowMs: nowMs)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 16)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .foregroundStyle(.white)
        .background(isUrgent ? Self.urgentFill : ManeuverBanner.fill, in: .rect(cornerRadius: 28, style: .continuous))
        .glassEffect(.clear, in: .rect(cornerRadius: 28, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    static let urgentFill = Color(light: Color(red: 0.72, green: 0.38, blue: 0.05), dark: Color(red: 0.55, green: 0.29, blue: 0.04))

    private var line: String { segment?.lineName ?? "" }

    private var isMissed: Bool {
        switch stage {
        case .missedVehicle, .missedStop: true
        default: false
        }
    }

    private var isUrgent: Bool { isMissed || (stage.ride?.alighting ?? false) }

    private var lineRow: some View {
        HStack(spacing: 8) {
            if !line.isEmpty { RouteBullet(label: line, color: segment?.lineColor, textColor: segment?.lineTextColor, size: .md) }
            if let toward = segment?.directionLabel?.nilIfEmpty ?? segment?.headsign?.nilIfEmpty {
                Image(systemName: "arrow.right").font(.footnote.weight(.semibold)).opacity(0.8)
                Text(verbatim: toward).font(.subheadline.weight(.semibold)).lineLimit(1)
            }
        }
    }

    @ViewBuilder
    private func content(nowMs: Double) -> some View {
        switch stage {
        case .wait(let boarding), .toStop(let boarding):
            Text(verbatim: TransitStageText.departure(boarding.departureMs, nowMs: nowMs))
                .font(.system(size: 34, weight: .bold)).monospacedDigit()
            Text(verbatim: "\(t("guidance.transit.from", ["stop": boarding.stop])) · \(TripDisplay.clock(Date(timeIntervalSince1970: boarding.departureMs / 1000), locale: locale))")
                .font(.body).opacity(0.85).lineLimit(1)
        case .riding(let ride):
            Text(verbatim: TransitStageText.alight(ride)).font(.system(size: 30, weight: .bold)).lineLimit(2)
            if !ride.alighting {
                HStack {
                    Text(verbatim: ride.stopsLeft > 1 ? t("guidance.transit.nextStop", ["stop": ride.nextStop]) : ride.alight).lineLimit(1)
                    Spacer(minLength: 8)
                    Text(verbatim: stops(ride, nowMs: nowMs)).monospacedDigit()
                }
                .font(.body).opacity(0.85)
            }
            if let text = afterText {
                Divider().overlay(.white.opacity(0.25))
                Text(verbatim: text).font(.subheadline.weight(.medium)).opacity(0.9).lineLimit(1)
            }
        case .missedVehicle:
            Text(verbatim: t("guidance.transit.missedVehicle", ["line": line])).font(.system(size: 24, weight: .bold)).lineLimit(2)
            anotherWay
        case .missedStop(_, let alight):
            Text(verbatim: t("guidance.transit.missedStop", ["stop": alight])).font(.system(size: 24, weight: .bold)).lineLimit(2)
            Text("guidance.transit.missedStopHint").font(.body).opacity(0.85)
            anotherWay
        }
    }

    private var anotherWay: some View {
        Button(action: onAnotherWay) {
            Text("guidance.transit.anotherRoute").font(.headline).frame(maxWidth: .infinity, minHeight: 36)
        }
        .buttonStyle(.bordered)
        .buttonBorderShape(.capsule)
        .tint(.white)
    }

    /// "3 stops · 6m".
    private func stops(_ ride: TransitRide, nowMs: Double) -> String {
        let stops = t("guidance.transit.stopsLeft", ["n": ride.stopsLeft], count: ride.stopsLeft)
        guard let minutes = TransitProgress.minutesUntil(ride.arrivalMs, nowMs: nowMs) else { return stops }
        return "\(stops) · \(DurationFormat.compact(Double(minutes) * 60))"
    }

    /// What follows getting off (`AfterRide.vue`).
    private var afterText: String? {
        let duration = { (sec: Double) in sec < 60 ? DurationFormat.short(sec) : DurationFormat.long(sec) }
        let place = { (to: String?) in to.map { " " + t("guidance.transit.toPlace", ["place": $0]) } ?? "" }
        switch after {
        case .transfer(let next, _, let walkSec):
            let change = [t("guidance.transit.after.change"), next.name, next.toward.map { "→ \($0)" }].compactMap { $0 }.joined(separator: " ")
            return walkSec.map { "\(change) · \(t("guidance.transit.after.walkFirst", ["duration": duration($0)]))" } ?? change
        case .walk(let seconds, let to, _):
            return t("guidance.transit.after.walk", ["duration": duration(seconds)]) + place(to)
        case .travel(let mode, let seconds, let to):
            let key = ["walking": "walk", "cycling": "cycle", "biking": "cycle", "driving": "drive"][mode] ?? "travel"
            return t("guidance.transit.after.\(key)", ["duration": duration(seconds)]) + place(to)
        case .arrive(let to):
            return to.map { t("guidance.transit.after.arriveAt", ["place": $0]) } ?? t("guidance.transit.after.arrive")
        case nil:
            return nil
        }
    }
}
