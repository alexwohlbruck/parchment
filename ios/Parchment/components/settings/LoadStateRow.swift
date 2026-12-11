import SwiftUI

/// Where a settings list stands while it fetches.
enum LoadState: Equatable { case loading, loaded, failed }

/// The row a list shows until its data arrives: a spinner, or "Can't connect" with Retry, as the Passkeys page (01).
struct LoadStateRow: View {
    let state: LoadState
    let retry: () async -> Void

    var body: some View {
        switch state {
        case .loading:
            ProgressView().frame(maxWidth: .infinity)
        case .failed:
            HStack {
                Label("auth.server.status.unreachable", systemImage: "wifi.exclamationmark")
                    .foregroundStyle(.secondary)
                Spacer()
                Button("offline.sync.retryAction") { Task { await retry() } }
            }
        case .loaded:
            EmptyView()
        }
    }
}
