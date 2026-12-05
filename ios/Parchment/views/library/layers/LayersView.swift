import SwiftUI

struct LayersView: View {
    let route: AppRoute

    var body: some View {
        ComingSoon(details: route.debugParams)
    }
}
