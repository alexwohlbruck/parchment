import SwiftUI

struct FriendDetailView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("friends.title")
    }
}
