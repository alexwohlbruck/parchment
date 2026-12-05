import SwiftUI

struct PublicCollectionView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(String(localized: "library.entities.collections.title.singular").capitalizedFirst)
    }
}
