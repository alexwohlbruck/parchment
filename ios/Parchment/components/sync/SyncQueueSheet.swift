import SwiftUI

/// The queued writes, in order, with Retry and Discard (`SyncQueuePanel.vue`). Closes itself when the queue empties.
struct SyncQueueSheet: View {
    private let sync = SyncStore.shared
    private let connectivity = ConnectivityStore.shared

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(sync.entries) { row($0) }
                } footer: {
                    if connectivity.isOffline { Text("offline.sync.willSync") }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("offline.sync.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(role: .close) { sync.reviewOpen = false }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func row(_ entry: QueuedMutation) -> some View {
        HStack(spacing: 12) {
            icon(entry.status).frame(width: 22)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: entry.label).font(.body).lineLimit(2)
                if entry.status == .failed {
                    Group {
                        if let error = entry.error { Text(verbatim: error) } else { Text("offline.sync.failed") }
                    }
                    .font(.subheadline)
                    .foregroundStyle(.red)
                }
            }
            Spacer(minLength: 0)
            if entry.status == .failed {
                Button { Task { await sync.retry(entry.id) } } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .buttonStyle(.borderless)
                .accessibilityLabel(Text("offline.sync.retryAction"))
            }
        }
        .frame(minHeight: 44)
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            if entry.status != .syncing {
                Button(role: .destructive) { discard(entry) } label: { Label("offline.sync.discard", systemImage: "trash") }
            }
        }
        .contextMenu {
            if entry.status == .failed {
                Button("offline.sync.retryAction", systemImage: "arrow.clockwise") { Task { await sync.retry(entry.id) } }
            }
            if entry.status != .syncing {
                Button("offline.sync.discard", systemImage: "trash", role: .destructive) { discard(entry) }
            }
        }
    }

    @ViewBuilder
    private func icon(_ status: MutationStatus) -> some View {
        switch status {
        case .pending: Image(systemName: "clock").foregroundStyle(.secondary)
        case .syncing: ProgressView().controlSize(.small)
        case .failed: Image(systemName: "exclamationmark.circle.fill").foregroundStyle(.red)
        }
    }

    private func discard(_ entry: QueuedMutation) {
        Task {
            if entry.status == .failed { await sync.dismiss(entry.id) } else { await sync.cancel(entry.id) }
        }
    }
}

extension View {
    /// Presents Pending changes from whichever sheet is on top, so Review works over any page.
    func syncQueueSheet(when active: Bool = true) -> some View {
        sheet(isPresented: Binding(get: { active && SyncStore.shared.reviewOpen }, set: { if !$0 { SyncStore.shared.reviewOpen = false } })) {
            SyncQueueSheet()
        }
    }
}
