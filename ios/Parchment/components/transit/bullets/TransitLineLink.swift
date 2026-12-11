import SwiftUI

/// Opens a line's page from what's drawn inside, zooming out of it (00c). Without a feed it's just the label.
struct TransitLineLink<Label: View>: View {
    @Environment(Router.self) private var router
    @Environment(SheetZoom.self) private var zoom
    let feedId: String?
    let routeId: String
    var trip: String?
    @ViewBuilder var label: Label

    @State private var source = "line|\(UUID().uuidString)"

    var body: some View {
        if let route {
            Button {
                zoom.push(route, from: source)
                router.push(route)
            } label: { label }
                .buttonStyle(.plain)
                .pushZoomSource(source)
        } else {
            label
        }
    }

    private var route: AppRoute? {
        guard let feedId, !feedId.isEmpty, !routeId.isEmpty else { return nil }
        return .transitRoute(feedId: feedId, routeId: routeId, query: TransitRouteQuery(trip: trip))
    }
}
