import ParchmentKit
import SwiftUI

/// `StationRouteBullet.vue`: a route's bullet as seen from a point, curated where the pyramid covering it knows the
/// line, the feed's own name and colours until then.
struct StationRouteBullet: View {
    let routeId: String
    var shortName: String?
    var longName: String?
    var color: String?
    var textColor: String?
    var routeType: RouteType.Value?
    var at: Coordinates?
    var size: RouteBullet.Size = .sm
    var title: String?

    @State private var portolan = PortolanStore.shared

    var body: some View {
        let curated = portolan.bullet(routeId: routeId, at: at, routeType: routeType, name: shortName?.nilIfEmpty ?? longName)
        RouteBullet(
            label: curated?.label.nilIfEmpty ?? RouteType.bulletLabel(shortName: shortName, longName: longName, type: routeType),
            color: curated?.color ?? color,
            textColor: curated?.color == nil ? textColor : nil,
            shape: curated?.shape,
            size: size,
            title: title
        )
        .task(id: at) { await portolan.ensureBullets(at: at) }
    }
}
