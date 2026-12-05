import SwiftUI

struct LookoutView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("palette.commands.goto.pages.lookout")
    }
}
