import SwiftUI

struct BehaviorPage: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.behavior.title")
    }
}
