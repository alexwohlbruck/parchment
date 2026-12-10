import ParchmentKit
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
                icon
                    .font(.footnote.weight(.semibold))
                    .frame(width: diameter, height: diameter)
                    .glassEffect(.regular.interactive(), in: .circle)
                    .overlay(alignment: .topTrailing) { badge(count) }
                    .frame(width: max(diameter, 44), height: height)
                    .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .help(label)
            .accessibilityLabel(Text(verbatim: count > 0 ? "\(label), \(t("offline.sync.pendingCount", ["count": count]))" : label))
            .transition(.opacity.combined(with: .scale(scale: 0.8)))
        }
    }

    private var diameter: CGFloat { (height * 0.73).rounded() }

    @ViewBuilder
    private func badge(_ count: Int) -> some View {
        if count > 0 {
            Text(count, format: .number)
                .font(.caption2.weight(.semibold).monospacedDigit())
                .foregroundStyle(.white)
                .padding(.horizontal, 4)
                .frame(minWidth: 16, minHeight: 16)
                .background(.tint, in: .capsule)
                .offset(x: 4, y: -4)
        }
    }

    @ViewBuilder
    private var icon: some View {
        if sync.isFlushing {
            ProgressView().controlSize(.small)
        } else if !sync.failed.isEmpty && !connectivity.isOffline {
            Image(systemName: "exclamationmark.circle.fill").foregroundStyle(.red)
        } else {
            Image(systemName: "wifi.slash")
                .foregroundStyle(.secondary)
                .symbolEffect(.pulse, isActive: connectivity.status == .reconnecting)
        }
    }

    private func tap() {
        if connectivity.isOffline { Task { _ = await ConnectivityService.shared.checkNow() } }
        if sync.hasWork { sync.reviewOpen = true }
    }
}
