import SwiftUI

struct TimelineView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("timeline.title")
    }
}
