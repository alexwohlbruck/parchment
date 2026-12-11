import SwiftUI

struct LayerEditorView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(route == .layerEditorNew ? "layers.editor.newTitle" : "layers.editor.editTitle")
    }
}
