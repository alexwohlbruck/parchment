import SwiftUI

struct ConnectOpenRouterView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("ask.connect.action")
    }
}
