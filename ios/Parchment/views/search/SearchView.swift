import SwiftUI

struct SearchView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("general.search")
    }
}
