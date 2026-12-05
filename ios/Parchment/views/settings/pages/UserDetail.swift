import SwiftUI

struct UserDetail: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.user-detail.title")
    }
}
