import SwiftUI

struct VehicleDetailView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("palette.commands.goto.pages.lookout")
    }
}
