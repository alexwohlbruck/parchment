import SwiftUI

struct PlaceView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(title)
    }

    private var title: String {
        if case .placeLocation(let name, _, _) = route { return name }
        return String(localized: "place.title")
    }
}
