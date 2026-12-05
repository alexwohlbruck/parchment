import SwiftUI

struct TripsView: View {
    let route: AppRoute

    var body: some View {
        ComingSoon(details: route.debugParams)
    }
}
