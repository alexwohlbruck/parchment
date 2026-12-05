import SwiftUI

extension View {
    /// The content sheet's close button, which always returns to the map. Back comes from the navigation stack.
    func sheetActionButtons() -> some View {
        toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button(role: .close) { Router.shared.home() }
            }
        }
    }
}
