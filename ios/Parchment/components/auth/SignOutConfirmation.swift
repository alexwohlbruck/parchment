import SwiftUI

extension View {
    /// The one sign-out confirmation, shared by every place that offers it.
    func signOutConfirmation(isPresented: Binding<Bool>) -> some View {
        alert("palette.commands.signOut.confirmTitle", isPresented: isPresented) {
            Button("general.cancel", role: .cancel) {}
            Button("palette.commands.signOut.name") {
                Task { await AuthStore.shared.signOut() }
            }
        } message: {
            Text("palette.commands.signOut.confirmDescription")
        }
    }
}
