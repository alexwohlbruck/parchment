import SwiftUI

struct RoutesView: View {
    let route: AppRoute

    var body: some View {
        ComingSoon(details: route.debugParams)
    }
}
