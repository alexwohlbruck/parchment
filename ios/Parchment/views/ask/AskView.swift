import SwiftUI

struct AskView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("ask.title")
    }
}
