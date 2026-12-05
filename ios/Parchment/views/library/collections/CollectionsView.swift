import SwiftUI

struct CollectionsView: View {
    let route: AppRoute

    var body: some View {
        ComingSoon(details: route.debugParams)
    }
}
