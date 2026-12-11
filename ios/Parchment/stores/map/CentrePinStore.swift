import Foundation
import Observation
import ParchmentKit

/// The fixed pin at the centre of the visible map while a view picks a point by moving the map under it (26's
/// *Location*): new notes, new places and moving a node.
@MainActor
@Observable
final class CentrePinStore {
    static var shared: CentrePinStore { WindowRegistry.shared.active.centrePin }

    /// The view showing the pin; only it hides it again.
    private(set) var owner: AppRoute?
    /// The coordinate under the pin's tip, kept current through every camera move.
    var point: Coordinates?

    @ObservationIgnored private let map: MapStore

    init(map: MapStore) {
        self.map = map
    }

    func show(for owner: AppRoute, at point: Coordinates) {
        self.owner = owner
        self.point = point
        map.frame(.fly(point, zoom: 18))
    }

    func hide(for owner: AppRoute) {
        guard self.owner == owner else { return }
        self.owner = nil
        point = nil
    }
}
