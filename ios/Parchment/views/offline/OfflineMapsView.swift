import SwiftUI

struct OfflineMapsView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("offlineMaps.title")
    }
}
