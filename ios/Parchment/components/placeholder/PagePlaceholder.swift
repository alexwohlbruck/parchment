import SwiftUI

/// A full-screen page still to be built, outside the map.
struct PagePlaceholder: View {
    let title: String
    let route: AppRoute

    @Environment(Router.self) private var router

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(verbatim: title)
                .font(.title.weight(.bold))
            ComingSoon(details: route.debugParams)
            Button("notFound.action", systemImage: "arrow.left") { router.home() }
                .buttonStyle(.bordered)
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(.systemBackground))
    }
}
