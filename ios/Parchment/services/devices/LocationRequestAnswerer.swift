import CoreLocation
import Foundation
import ParchmentKit
import UIKit

/// Answers `location:requested` while the app runs (20h-c *The device's answer*): resolve the id, pick a fix under the
/// power rules, send it to friends when this is the primary, then report it to the user's own devices.
@MainActor
final class LocationRequestAnswerer {
    static let shared = LocationRequestAnswerer()

    private let service = DevicesService()
    private let ledger = RequestLedger()

    func answer(_ requestId: String) async {
        guard ledger.claim(requestId) else { return }
        let task = UIApplication.shared.beginBackgroundTask(withName: "location-request")
        defer { if task != .invalid { UIApplication.shared.endBackgroundTask(task) } }
        guard let request = try? await service.resolveRequest(requestId) else { return }
        let sharing = LocationSharingStore.shared
        guard let location = await OneShotLocator.fix(still: sharing.isStill ? true : nil) else { return }
        let fix = LocationData(location)
        if request.kind == .friend || DevicesStore.shared.isThisPrimary {
            await sharing.answer(fix, viewers: request.viewers, requestId: requestId)
        }
        await DevicesStore.shared.send(fix)
    }
}
