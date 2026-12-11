import SwiftUI

struct QuickEditNewView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("quickEdit.addTitle")
    }
}
