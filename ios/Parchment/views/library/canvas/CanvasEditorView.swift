import SwiftUI

struct CanvasEditorView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(String(localized: "library.entities.canvases.title.singular").capitalizedFirst)
    }
}
