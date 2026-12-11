import ParchmentKit
import SwiftUI

/// What happens after a missed boarding (`MissedRecovery.vue`): finding the next way, the line's later run taken with
/// any clearly sooner plan beside it, or the plans to choose from.
struct MissedRecoveryCard: View {
    let view: MissedRecoveryStore.View
    let onTake: (MissedRecoveryStore.Plan) -> Void
    let onOtherRoutes: () -> Void

    @Environment(\.locale) private var locale

    var body: some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: 15)) { context in
            VStack(alignment: .leading, spacing: 0) {
                content(nowMs: context.date.timeIntervalSince1970 * 1000)
                if view != .pending {
                    Divider().padding(.leading, 16)
                    Button(action: onOtherRoutes) {
                        Text("guidance.recovery.otherRoutes").font(.body).frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    }
                    .padding(.horizontal, 16)
                }
            }
        }
        .glassEffect(.regular, in: .rect(cornerRadius: 26))
    }

    @ViewBuilder
    private func content(nowMs: Double) -> some View {
        switch view {
        case .pending:
            HStack(spacing: 10) {
                ProgressView()
                Text("guidance.recovery.finding").font(.subheadline).foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .padding(.horizontal, 16)
        case .retimed(let line, let departureMs, let arrivalMs, let delayMs, let better):
            if let better {
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: t("guidance.recovery.take", ["lines": lines(better), "stop": boarding(better)]))
                            .font(.headline).lineLimit(2)
                        Text(verbatim: t("guidance.recovery.orWait", ["line": line, "time": clock(arrivalMs)]))
                            .font(.subheadline).foregroundStyle(.secondary).monospacedDigit().lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Button { onTake(better) } label: {
                        Text("guidance.recovery.switch").font(.headline).padding(.horizontal, 6).frame(minHeight: 36)
                    }
                    .buttonStyle(.glassProminent)
                    .buttonBorderShape(.capsule)
                    .tint(.green)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
            } else {
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: t("guidance.recovery.next", ["line": line, "duration": DurationFormat.compact(max(0, (departureMs - nowMs) / 1000))]))
                        .font(.headline)
                    Text(verbatim: arrival(arrivalMs, delayMs: delayMs)).font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
                }
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
            }
        case .choose(let options):
            ForEach(Array(options.enumerated()), id: \.offset) { index, plan in
                if index > 0 { Divider().padding(.leading, 16) }
                Button { onTake(plan) } label: { optionRow(plan) }
                    .buttonStyle(.plain)
            }
        }
    }

    private func optionRow(_ plan: MissedRecoveryStore.Plan) -> some View {
        HStack(spacing: 8) {
            HStack(spacing: 4) {
                ForEach(Array(rides(plan).enumerated()), id: \.offset) { _, ride in
                    RouteBullet(label: ride.lineName ?? "", color: ride.lineColor, textColor: ride.lineTextColor, size: .sm)
                }
            }
            Text(verbatim: t("guidance.recovery.fromAt", ["stop": boarding(plan), "time": clock(plan.departureMs)]))
                .font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
            Spacer(minLength: 8)
            Text(verbatim: t("guidance.recovery.arrive", ["time": clock(plan.arrivalMs)])).font(.subheadline.weight(.semibold)).monospacedDigit()
        }
        .frame(minHeight: 44)
        .padding(.horizontal, 16)
        .contentShape(.rect)
    }

    private func rides(_ plan: MissedRecoveryStore.Plan) -> [TransitSegmentInput] { plan.itinerary.segments.filter { $0.mode == "transit" } }
    private func boarding(_ plan: MissedRecoveryStore.Plan) -> String { rides(plan).first?.departureStop?.name ?? "" }
    private func lines(_ plan: MissedRecoveryStore.Plan) -> String { TransitStageText.lineSequence(rides(plan).map { $0.lineName ?? "" }) }
    private func clock(_ ms: Double) -> String { TripDisplay.clock(Date(timeIntervalSince1970: ms / 1000), locale: locale) }

    private func arrival(_ arrivalMs: Double, delayMs: Double) -> String {
        let at = t("guidance.recovery.arrive", ["time": clock(arrivalMs)])
        return delayMs >= 60_000 ? "\(at) (\(t("guidance.recovery.later", ["duration": DurationFormat.long(delayMs / 1000)])))" : at
    }
}
