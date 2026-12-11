import ParchmentKit
import SwiftUI

struct NoteDetailView: View {
    let id: String
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(t("notes.noteTitle", ["id": id]))
    }
}
