import SwiftUI

struct ViewUnavailableView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("offline.viewUnavailable.title")
    }
}
