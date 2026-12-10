import SwiftUI

/// Offline, reconnecting or writes waiting, beside the account button (`SyncStatus.vue`). Hidden otherwise.
struct SyncStatusChip: View {
    var height: CGFloat = 44

    private let sync = SyncStore.shared
    private let connectivity = ConnectivityStore.shared

    var body: some View {
        if connectivity.isOffline || sync.hasWork {
            let label = sync.chipLabel(status: connectivity.status)
            let count = sync.pendingCount
            Button(action: tap) {
                ViewThatFits(in: .horizontal) {
                    content(label: label, count: count)
                    content(label: nil, count: count)
                }
                .frame(height: height)
                .glassEffect(.regular.interactive(), in: .capsule)
                .contentShape(.capsule)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(verbatim: "\(label), \(t("offline.sync.pendingCount", ["count": count]))"))
            .transition(.opacity.combined(with: .scale(scale: 0.9)))
        }
    }

    /// Without the label where the search field leaves no room for it, as on the peeking bar.
    private func content(label: String?, count: Int) -> some View {
        HStack(spacing: 6) {
            icon
            if let label { Text(label).font(.footnote.weight(.medium)).lineLimit(1) }
            if count > 0 {
                Text(count, format: .number).font(.footnote.monospacedDigit()).foregroundStyle(.secondary)
            }
        }
        .padding(.horizontal, label == nil && count == 0 ? 0 : 12)
        .frame(minWidth: height)
        .fixedSize()
    }

    @ViewBuilder
    private var icon: some View {
        if sync.isFlushing {
            ProgressView().controlSize(.small)
        } else if !sync.failed.isEmpty && !connectivity.isOffline {
            Image(systemName: "exclamationmark.circle.fill").foregroundStyle(.red)
        } else {
            Image(systemName: "wifi.slash").foregroundStyle(.secondary)
        }
    }

    private func tap() {
        if connectivity.isOffline { Task { _ = await ConnectivityService.shared.checkNow() } }
        if sync.hasWork { sync.reviewOpen = true }
    }
}
