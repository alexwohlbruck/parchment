import SwiftUI

/// Nothing to show and no connection (`offline.emptyState.*`), with Retry. A list whose items can be made offline
/// passes [create] in place of Retry, and says they'll sync (`offline-actions`).
struct OfflineListState<Create: View>: View {
    var retry: () -> Void
    @ViewBuilder var create: Create

    var body: some View {
        ContentUnavailableView {
            Label("offline.emptyState.title", systemImage: "wifi.slash")
        } description: {
            Text(Create.self == EmptyView.self ? "offline.emptyState.description" : "offline.emptyState.descriptionCreatable")
        } actions: {
            if Create.self == EmptyView.self {
                Button("offline.retry", action: retry)
                    .buttonStyle(.bordered)
            } else {
                create
            }
        }
    }
}

extension OfflineListState where Create == EmptyView {
    init(retry: @escaping () -> Void) {
        self.init(retry: retry) { EmptyView() }
    }
}
