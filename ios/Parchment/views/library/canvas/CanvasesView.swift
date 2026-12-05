import SwiftUI

struct CanvasesView: View {
    let route: AppRoute

    var body: some View {
        ComingSoon(details: route.debugParams)
    }
}
