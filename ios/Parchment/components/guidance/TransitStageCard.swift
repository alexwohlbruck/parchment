import ParchmentKit
import SwiftUI

/// The transit stage in the banner's place (`TransitStageCard.vue`): the line and where it's heading, the countdown
/// or when to get off large, and what's next. Missing the vehicle or the stop turns it amber with a way on.
struct TransitStageCard: View {
    let stage: TransitStage
    let segment: TransitSegmentInput?
    let after: AfterRide?
    var certainty: RideCertainty?
    let onAnotherWay: () -> Void
    var onGotOff: () -> Void = {}
    /// Missed: the line's next run, nil while recovery shows its own way on.
    var onNextRun: (() -> Void)?
    var noLaterRun = false
    /// Where the booked vehicle is, while waiting for it.
    var approach: VehicleSwitchStore.BoardingApproach?
    /// Under a station step: just the line and the countdown while waiting.
    var compact = false
    var picking = false
    /// Waiting: opens the other runs.
    var onPickRun: (() -> Void)?

    @Environment(\.locale) private var locale

    var body: some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
            let nowMs = context.date.timeIntervalSince1970 * 1000
            VStack(alignment: .leading, spacing: 8) {
                if stage.boarding != nil && !isMissed || stage.ride != nil { lineRow(nowMs: nowMs) }
                if !(compact && isWaiting) { content(nowMs: nowMs) }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, compact ? 12 : 16)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .foregroundStyle(.white)
        .modifier(BannerCard(fill: isUrgent ? Self.urgentFill : ManeuverBanner.fill, shown: !compact))
        .accessibilityElement(children: .contain)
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

    private var isWaiting: Bool {
        if case .wait = stage { return true }
        return false
    }

    private func lineRow(nowMs: Double) -> some View {
        HStack(spacing: 8) {
            if !line.isEmpty { RouteBullet(label: line, color: segment?.lineColor, textColor: segment?.lineTextColor, size: .md) }
            if let toward = segment?.directionLabel?.nilIfEmpty ?? segment?.headsign?.nilIfEmpty {
                Image(systemName: "arrow.right").font(.footnote.weight(.semibold)).opacity(0.8)
                Text(verbatim: toward).font(.subheadline.weight(.semibold)).lineLimit(1)
            }
            if compact, case .wait(let boarding) = stage {
                Spacer(minLength: 8)
                Text(verbatim: TransitStageText.departure(boarding.departureMs, nowMs: nowMs)).font(.headline).monospacedDigit()
                    .fixedSize()
            }
        }
    }

    @ViewBuilder
    private func content(nowMs: Double) -> some View {
        switch stage {
        case .wait(let boarding), .toStop(let boarding):
            Text(verbatim: TransitStageText.departure(boarding.departureMs, nowMs: nowMs))
                .scaledFont(34, weight: .bold, relativeTo: .largeTitle, cap: .accessibility2).monospacedDigit()
            fromRow(boarding)
            if case .wait = stage, let text = vehicleNow(nowMs: nowMs) {
                Label(text, systemImage: RouteVehicleDot.symbol(RouteType.key(segment?.routeType.map { .planner($0) }))).font(.subheadline.weight(.medium)).opacity(0.9).lineLimit(1)
            }
        case .riding(let ride):
            Text(verbatim: TransitStageText.alight(ride)).scaledFont(30, weight: .bold, relativeTo: .largeTitle, cap: .accessibility2).lineLimit(2)
            if !ride.alighting {
                HStack(spacing: 6) {
                    Text(verbatim: ride.stopsLeft > 1 ? t("guidance.transit.nextStop", ["stop": ride.nextStop]) : ride.alight).lineLimit(1)
                    Spacer(minLength: 8)
                    if let certainty, certainty != .live {
                        Image(systemName: "cellularbars", variableValue: certainty == .uncertain ? 0 : 0.34)
                            .font(.footnote)
                            .accessibilityLabel(Text("guidance.transit.estimated"))
                    }
                    Text(verbatim: stops(ride, nowMs: nowMs)).monospacedDigit()
                }
                .font(.body).opacity(0.85)
            }
            Divider().overlay(.white.opacity(0.25))
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    if let text = afterText {
                        Text(verbatim: text).font(.subheadline.weight(.medium)).opacity(0.9).lineLimit(2)
                    }
                    if case .walk(_, _, let exit?) = after {
                        Text(verbatim: t("guidance.transit.after.exit", ["exit": exit])).font(.subheadline).opacity(0.75).lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
                Button(action: onGotOff) {
                    Text("guidance.transit.gotOff").font(.subheadline.weight(.semibold)).padding(.horizontal, 4).frame(minHeight: 30)
                }
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .tint(.white)
            }
        case .missedVehicle:
            Text(verbatim: t("guidance.transit.missedVehicle", ["line": line])).scaledFont(24, weight: .bold, relativeTo: .title, cap: .accessibility2).lineLimit(2)
            if noLaterRun { Text("guidance.transit.noLaterRun").font(.body).opacity(0.85) }
            if let onNextRun {
                HStack(spacing: 8) {
                    Button(action: onNextRun) {
                        Text(verbatim: line.isEmpty ? t("guidance.transit.nextDeparture") : t("guidance.transit.nextLine", ["line": line]))
                            .font(.headline).frame(maxWidth: .infinity, minHeight: 36)
                    }
                    .buttonStyle(.glassProminent)
                    .buttonBorderShape(.capsule)
                    .tint(.white.opacity(0.9))
                    .foregroundStyle(Self.urgentFill)
                    .disabled(noLaterRun)
                    anotherWay
                }
            }
        case .missedStop(_, let alight):
            Text(verbatim: t("guidance.transit.missedStop", ["stop": alight])).scaledFont(24, weight: .bold, relativeTo: .title, cap: .accessibility2).lineLimit(2)
            Text("guidance.transit.missedStopHint").font(.body).opacity(0.85)
            anotherWay
        }
    }

    /// "From 7th Street · 7:32 AM", opening the other runs while waiting.
    @ViewBuilder
    private func fromRow(_ boarding: TransitBoarding) -> some View {
        let from = "\(t("guidance.transit.from", ["stop": boarding.stop])) · \(TripDisplay.clock(Date(timeIntervalSince1970: boarding.departureMs / 1000), locale: locale))"
        let text = Text(verbatim: from).font(.body).lineLimit(1)
        if let onPickRun, isWaiting {
            Button(action: onPickRun) {
                HStack(spacing: 6) {
                    text
                    Spacer(minLength: 4)
                    Image(systemName: "chevron.down").font(.footnote.weight(.semibold)).rotationEffect(.degrees(picking ? 180 : 0))
                }
                .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .opacity(0.85)
            .accessibilityLabel(Text("guidance.transit.otherRuns"))
            .accessibilityValue(from)
        } else {
            text.opacity(0.85)
        }
    }

    /// "At the stop" or "800 m away", from a recent position of the booked vehicle.
    private func vehicleNow(nowMs: Double) -> String? {
        guard let approach, approach.segmentIndex == stage.segmentIndex, !approach.approach.passed,
              nowMs - approach.approach.atMs <= VehicleApproach.stalePositionMs
        else { return nil }
        if approach.approach.meters < Self.atStopMeters { return t("guidance.transit.vehicleAtStop") }
        return t("guidance.transit.vehicleAway", ["distance": DistanceFormat.format(meters: approach.approach.meters, units: AppStore.shared.unitSystem)])
    }

    private static let atStopMeters = 40.0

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

/// The banner's green card; off where the card shares one with a station step above it.
struct BannerCard: ViewModifier {
    let fill: Color
    var shown = true

    func body(content: Content) -> some View {
        if shown {
            content
                .background(fill, in: .rect(cornerRadius: 28, style: .continuous))
                .glassEffect(.clear, in: .rect(cornerRadius: 28, style: .continuous))
        } else {
            content
        }
    }
}
