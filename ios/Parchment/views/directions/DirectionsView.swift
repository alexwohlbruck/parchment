import SwiftUI

struct DirectionsView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("directions.title")
    }
}
