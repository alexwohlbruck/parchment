import SwiftUI

struct NewOfflineMapView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("offlineMaps.new.title")
    }
}
