import SwiftUI

struct RoutePreviewView: View {
    let route: AppRoute

    var body: some View {
        ImmersivePlaceholder(title: "guidance.preview.title", route: route)
    }
}
