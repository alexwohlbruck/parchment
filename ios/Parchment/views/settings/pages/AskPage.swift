import SwiftUI

struct AskPage: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.ask.title")
    }
}
