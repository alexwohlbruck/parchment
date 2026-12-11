import ParchmentKit
import SwiftUI

/// The sheet's peek while driving to the end (`GuidanceSummary.vue`, `GuidanceEta.vue`): time left large in forest,
/// the arrival time and distance under it, and End.
struct GuidanceSummary: View {
    let store: GuidanceStore
    let onEnd: () -> Void

    @Environment(\.locale) private var locale
    private let app = AppStore.shared

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                if let summary = store.summary {
                    DurationText(seconds: summary.remainingSeconds, valueFont: .system(size: 34, weight: .bold),
                                 unitFont: .system(size: 20, weight: .semibold))
                        .foregroundStyle(Color(uiColor: UIColor { PaletteHue.forest.shade($0.userInterfaceStyle == .dark ? 400 : 600) }))
                    Text(verbatim: detail(summary))
                        .scaledFont(15, relativeTo: .subheadline)
                        .foregroundStyle(.secondary)
                        .monospacedDigit()
                } else {
                    Text("guidance.waitingForLocation").font(.headline).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
            Button(role: .destructive, action: onEnd) {
                Text("guidance.exitShort").font(.headline).frame(minWidth: 64)
            }
            .buttonStyle(.borderedProminent)
            .tint(.red)
            .buttonBorderShape(.capsule)
            .controlSize(.large)
            .accessibilityLabel(Text("guidance.exit"))
        }
    }

    /// "8:42 PM · 3.2 mi".
    private func detail(_ summary: ProgressSummary) -> String {
        let clock = TripDisplay.clock(Date.now.addingTimeInterval(summary.remainingSeconds), locale: locale)
        return "\(clock) · \(DistanceFormat.format(meters: summary.remainingMeters, units: app.unitSystem))"
    }
}

/// The sheet once arrived (`ArrivalPanel.vue`): a flag tile, where and when, Continue to the next leg, and Done.
struct ArrivalPanel: View {
    let store: GuidanceStore
    let onDone: () -> Void

    @Environment(\.locale) private var locale

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                Image(systemName: "flag.checkered")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .background(Color(uiColor: PaletteHue.forest.shade(600)), in: .rect(cornerRadius: 10, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: store.session?.destination ?? t("guidance.arrival.destination")).font(.headline).lineLimit(2)
                    if let at = store.arrivedAt {
                        Text(verbatim: t("guidance.arrival.at", ["time": TripDisplay.clock(at, locale: locale)]))
                            .font(.subheadline).foregroundStyle(.secondary)
                    }
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 10) {
                if let mode = store.session?.roamMode {
                    Button { store.startRoam(mode) } label: {
                        Text(t("guidance.free.keepGoing.\(mode.rawValue)")).frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                } else if store.nextLeg != nil {
                    Button { store.continueToNextLeg() } label: { Text("guidance.arrival.continue").frame(maxWidth: .infinity) }
                        .buttonStyle(.borderedProminent)
                }
                Button(action: onDone) { Text("guidance.arrival.done").frame(maxWidth: .infinity) }
                    .buttonStyle(.bordered)
            }
            .controlSize(.large)
            .buttonBorderShape(.capsule)
        }
    }
}

/// What to do at the end of a segment for 10 s (`SegmentHandoff.vue`): park, get in the car, keep going, then what
/// follows, and Go.
struct HandoffCard: View {
    let handoff: Handoff
    let onGo: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: t("guidance.handoff.\(handoff.kind.rawValue)", ["station": handoff.station ?? ""]))
                    .font(.headline)
                Text(verbatim: then).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
            }
            Spacer(minLength: 0)
            Button("guidance.handoff.go", action: onGo)
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
        }
        .padding(16)
        .glassEffect(.regular, in: .rect(cornerRadius: 24, style: .continuous))
    }

    private var then: String {
        let mode = t("guidance.handoff.modes.\(TravelMode.canonical(handoff.nextMode))")
        let duration = DurationFormat.long(handoff.nextDuration)
        if let place = handoff.nextEnd { return t("guidance.handoff.thenTo", ["mode": mode, "duration": duration, "place": place]) }
        return t("guidance.handoff.then", ["mode": mode, "duration": duration])
    }
}
