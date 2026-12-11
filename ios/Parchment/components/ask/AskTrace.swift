import ParchmentKit
import SwiftUI

/// `AskTrace.vue`: while running, the latest step's label and a ticking time over the open steps; once finished,
/// "Searched for Ns", which opens them.
struct AskTrace: View {
    let exchange: AskExchange

    @State private var expanded = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if exchange.status == .running {
                loader
                steps
            } else if !exchange.steps.isEmpty {
                Button {
                    withAnimation(.disclosure(reduceMotion: reduceMotion)) { expanded.toggle() }
                } label: {
                    HStack(spacing: 4) {
                        Text(verbatim: t("ask.trace.searchedFor", ["seconds": seconds]))
                        Image(systemName: "chevron.down")
                            .font(.caption.weight(.semibold))
                            .rotationEffect(.degrees(expanded ? 180 : 0))
                    }
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
                steps.disclosureReveal(expanded)
            }
        }
    }

    private var seconds: Int {
        max(1, Int(((exchange.finishedAt ?? .now).timeIntervalSince(exchange.startedAt)).rounded()))
    }

    private var loader: some View {
        HStack(spacing: 8) {
            Image(systemName: "sparkle")
                .foregroundStyle(Theme.primary)
                .symbolEffect(.variableColor.iterative, isActive: !reduceMotion)
            Text(verbatim: exchange.steps.last(where: { $0.status == .running })?.label ?? t("ask.starting"))
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .accessibilityAddTraits(.updatesFrequently)
            SwiftUI.TimelineView(.periodic(from: exchange.startedAt, by: 0.1)) { context in
                Text(verbatim: String(format: "%.1fs", max(0, context.date.timeIntervalSince(exchange.startedAt))))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.tertiary)
            }
            .accessibilityHidden(true)
        }
    }

    private var steps: some View {
        VStack(alignment: .leading, spacing: 6) {
            ForEach(exchange.steps) { step in
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Group {
                        switch step.status {
                        case .running: ProgressView().controlSize(.mini)
                        case .failed: Image(systemName: "xmark").foregroundStyle(.red)
                        case .done: Image(systemName: AskText.toolSymbol(step.tool)).foregroundStyle(.secondary)
                        }
                    }
                    .frame(width: 16)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: step.label)
                        if let detail = step.detail, !detail.isEmpty {
                            Text(verbatim: detail)
                                .font(.caption.monospaced())
                                .lineLimit(3)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(.fill.tertiary, in: .rect(cornerRadius: 6))
                        }
                        if let found = step.found {
                            Text(verbatim: t("ask.trace.found", ["count": found], count: found)).foregroundStyle(.secondary)
                        }
                    }
                }
                .font(.footnote)
            }
        }
        .padding(.leading, 10)
        .overlay(alignment: .leading) { Rectangle().fill(.separator).frame(width: 1) }
    }
}
