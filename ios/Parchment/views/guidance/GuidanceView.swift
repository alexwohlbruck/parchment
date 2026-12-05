import SwiftUI

struct GuidanceView: View {
    let route: AppRoute

    var body: some View {
        ImmersivePlaceholder(title: "guidance.settings.title", route: route)
    }
}
