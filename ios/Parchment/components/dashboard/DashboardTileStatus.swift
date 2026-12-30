import ParchmentKit
import SwiftUI

/// Each tile's ongoing work, read from the stores that already track it (30).
@MainActor
enum DashboardTileStatus {
    static func status(for route: AppRoute) -> TileStatus? {
        #if DEBUG
        if let scenario = LaunchOptions.tileStatusFixture { return TileStatusFixture.status(scenario, route) }
        #endif
        return switch route {
        case .library(let tab): library(tab)
        case .ask: TileStatuses.ask(running: AskStore.shared.isRunning, unseen: AskStore.shared.unseen)
        case .lookout:
            TileStatuses.lookout(invitations: FriendsStore.shared.pendingIncomingCount, sharingWith: LocationSharingStore.shared.activeCount)
        case .timeline: TileStatuses.timeline(recording)
        case .offlineMaps: offlineMaps
        default: nil
        }
    }

    static var askOffered: Bool {
        #if DEBUG
        if LaunchOptions.tileStatusFixture != nil { return true }
        #endif
        return AskStore.shared.isOffered
    }

    /// A question still running, or answered while Ask was closed, reopens its conversation.
    static var askRoute: AppRoute {
        let store = AskStore.shared
        guard store.isRunning || store.unseen != nil, let thread = store.threadId else { return .ask() }
        return .ask(AskQuery(thread: thread))
    }

    static func text(_ status: TileStatus) -> String {
        t(status.text.key, status.text.params, count: status.text.count)
    }

    private static var offlineMaps: TileStatus? {
        let store = OfflineStore.shared
        return TileStatuses.offlineMaps(store.regions.map {
            .init(status: $0.status, percent: store.percent($0), total: $0.total, failed: $0.failed)
        })
    }

    private static var recording: TileStatuses.Recording {
        switch LocationRecordingStore.shared.status {
        case .recording, .saved, .savingBattery: .recording
        case .paused: .paused
        default: .off
        }
    }

    private static func library(_ tab: LibraryKind) -> TileStatus? {
        let tile: TileStatuses.LibraryTile? = switch tab {
        case .collections: .collections
        case .routes: .routes
        case .canvases: .canvases
        default: nil
        }
        guard let tile else { return nil }
        return TileStatuses.library(SyncStore.shared.entries.map { .init(type: $0.type, failed: $0.status == .failed) }, tile: tile)
    }
}

/// A mark on the tile's icon corner: a spinner, a pulse for live work, a dot for something new. Progress is a bar instead.
struct TileStatusBadge: View {
    let status: TileStatus
    let tint: Color

    var body: some View {
        Group {
            switch status.indicator {
            case .spinner:
                ProgressView().controlSize(.mini).frame(width: 14, height: 14).background(Color.knockout, in: .circle)
            case .live:
                Image(systemName: "circle.fill").font(.system(size: 10)).foregroundStyle(tint)
                    .symbolEffect(.pulse, options: .repeating)
                    .padding(2).background(Color.knockout, in: .circle)
            case .dot:
                Circle().fill(tint).frame(width: 10, height: 10).padding(2).background(Color.knockout, in: .circle)
            case .progress, .none:
                EmptyView()
            }
        }
        .accessibilityHidden(true)
    }
}
