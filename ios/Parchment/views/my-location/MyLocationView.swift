import SwiftUI

struct MyLocationView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("myLocation.title")
    }
}
