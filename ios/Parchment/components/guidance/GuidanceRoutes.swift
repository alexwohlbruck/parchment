import ParchmentKit
import SwiftUI

/// Other ways to the segment's end (`RoutesPanel.vue`): the current route and each candidate by how much time it
/// gains, with its street and protected share. Pressing a row shows its line; tapping takes it.
struct GuidanceRoutes: View {
    let alternatives: AlternativeRoutesStore
    let onDone: () -> Void

    var body: some View {
        List {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                Button {
                    if !row.isCurrent { alternatives.take(row.candidate) }
                    onDone()
                } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: row.title).font(.body.weight(.semibold))
                        Text(verbatim: row.detail).font(.subheadline).foregroundStyle(.secondary).monospacedDigit().lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(.rect)
                }
                .buttonStyle(PressReporting { pressed in alternatives.preview(pressed && !row.isCurrent ? row.candidate : nil) })
            }
        }
        .overlay {
            if rows.isEmpty {
                if alternatives.isLoading {
                    ProgressView("guidance.alternatives.loading")
                } else {
                    ContentUnavailableView("guidance.alternatives.empty", systemImage: "arrow.triangle.branch")
                }
            }
        }
        .contentMargins(.top, 4, for: .scrollContent)
        .navigationTitle("guidance.alternatives.title")
        .navigationBarTitleDisplayMode(.inline)
        .task { await alternatives.fetchCandidates() }
        .onDisappear { alternatives.preview(nil) }
    }

    private struct Row {
        var candidate: AlternativeRoutesStore.Candidate
        var isCurrent: Bool
        var title: String
        var detail: String
    }

    private var rows: [Row] {
        let list = alternatives.candidates
        let current = Alternatives.currentCandidate(list)
        let baseline = current?.metrics.duration ?? alternatives.stretch?.remaining ?? 0
        return list.map { candidate in
            let isCurrent = current.map { $0.overlap == candidate.overlap && $0.metrics == candidate.metrics } ?? false
            let delta = candidate.metrics.duration - baseline
            let title = isCurrent ? t("guidance.alternatives.current")
                : abs(delta) < 30 ? t("guidance.alternatives.sameTime")
                : t("guidance.alternatives.\(delta < 0 ? "faster" : "slower")", ["duration": DurationFormat.compact(abs(delta))])
            var detail = [DurationFormat.compact(candidate.metrics.duration)]
            if let via = candidate.metrics.via { detail.append(t("guidance.alternatives.via", ["street": via])) }
            let protected = Int((candidate.metrics.protectedShare * 100).rounded())
            if protected > 0 { detail.append(t("guidance.alternatives.protectedShare", ["n": protected])) }
            return Row(candidate: candidate, isCurrent: isCurrent, title: title, detail: detail.joined(separator: " · "))
        }
    }
}

/// A plain list-row button style that reports when it's held down.
private struct PressReporting: ButtonStyle {
    let onPress: (Bool) -> Void

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(.primary)
            .opacity(configuration.isPressed ? 0.6 : 1)
            .onChange(of: configuration.isPressed) { _, pressed in onPress(pressed) }
    }
}
