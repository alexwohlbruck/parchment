import SwiftUI

extension View {
    /// Detents for every sheet in the app: a scroll inside the sheet first grows it to its tallest detent, and a scroll
    /// back down from the top of the content shrinks it again, as Maps' sheets behave.
    func sheetDetents(_ detents: Set<PresentationDetent>) -> some View {
        presentationDetents(detents).presentationContentInteraction(.resizes)
    }

    func sheetDetents(_ detents: Set<PresentationDetent>, selection: Binding<PresentationDetent>) -> some View {
        presentationDetents(detents, selection: selection).presentationContentInteraction(.resizes)
    }
}
