import Foundation
import Observation
import ParchmentKit

/// The phone's side of 31k's one owner at a time: whether the watch is guiding, for the banner, and the banner's
/// *Continue here* and End.
@Observable
final class WatchOwnershipStore {
    static let shared = WatchOwnershipStore()

    private(set) var watchGuiding = false
    private var dismissed = false

    var showsBanner: Bool { watchGuiding && !dismissed }

    func set(watchGuiding: Bool) {
        if watchGuiding, !self.watchGuiding { dismissed = false }
        self.watchGuiding = watchGuiding
    }

    /// Put away for this trip; the watch keeps guiding.
    func dismissBanner() {
        dismissed = true
    }

    /// The watch answers by handing its trip over, which starts guidance here.
    func continueHere() {
        Task { _ = await WatchLinkService.shared.ask(.ownership(WatchOwnership(owner: .phone))) }
    }

    /// Ends on both.
    func end() {
        watchGuiding = false
        Task { _ = await WatchLinkService.shared.ask(.ownership(WatchOwnership(owner: .none))) }
    }
}
