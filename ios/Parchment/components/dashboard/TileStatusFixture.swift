#if DEBUG
import Foundation

/// `--tile-status-fixture <scenario>`: every tile's status from one scenario, through the real model (30).
@MainActor
enum TileStatusFixture {
    static func status(_ scenario: String, _ route: AppRoute) -> TileStatus? {
        let failed = scenario == "failed", settled = scenario == "settled"
        switch route {
        case .offlineMaps:
            let status: OfflineRegionStatus = failed ? .failed : settled ? .paused : .downloading
            return TileStatuses.offlineMaps([.init(status: status, percent: 47, total: 1000, failed: failed ? 2 : 0)])
        case .ask:
            return TileStatuses.ask(running: scenario == "busy", unseen: failed ? .error : settled ? .done : nil)
        case .lookout:
            return failed ? nil : TileStatuses.lookout(invitations: settled ? 2 : 0, sharingWith: 3)
        case .timeline:
            return TileStatuses.timeline(failed ? .off : settled ? .paused : .recording)
        case .library(let tab):
            let queue = [TileStatuses.QueuedChange(type: "bookmark:create", failed: false),
                         .init(type: "bookmark:update", failed: false), .init(type: "canvas:update", failed: failed)]
            return switch tab {
            case .collections: TileStatuses.library(queue, tile: .collections)
            case .canvases: TileStatuses.library(queue, tile: .canvases)
            default: nil
            }
        default:
            return nil
        }
    }
}
#endif
