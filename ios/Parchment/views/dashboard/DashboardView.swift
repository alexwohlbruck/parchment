import SwiftUI

struct DashboardView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("dashboard.title")
    }
}
