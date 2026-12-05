import SwiftUI

struct QuickEditElementView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("quickEdit.editPlace")
    }
}
