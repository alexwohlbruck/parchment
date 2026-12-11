import SwiftUI

/// Signed out, a public link opens its view over the map instead of the sign-in screen: no dashboard, controls or
/// account button. Closing the sheet leaves for sign-in.
struct PublicLinkShell: View {
    @State private var detent = PresentationDetent.medium

    @Environment(Router.self) private var router

    var body: some View {
        MapView(controlsVisible: false)
            .sheet(isPresented: Binding(get: { router.route.isPublicLink }, set: { if !$0 { router.home() } })) {
                NavigationStack {
                    MapRouteView(route: router.route)
                }
                .overlay(alignment: .topTrailing) { SheetCloseButton() }
                .presentationDetents([.height(125), .medium, .large], selection: $detent)
                .presentationBackgroundInteraction(.enabled(upThrough: .medium))
            }
    }
}

extension AppRoute {
    /// The only routes that open without a session (`router/guards.ts`).
    var isPublicLink: Bool {
        switch self {
        case .collectionPublic, .routePublic, .canvasPublic: true
        default: false
        }
    }
}
