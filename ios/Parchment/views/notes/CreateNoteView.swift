import SwiftUI

struct CreateNoteView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("notes.createNote")
    }
}
