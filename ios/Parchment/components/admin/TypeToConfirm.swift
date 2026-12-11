import ParchmentKit
import SwiftUI

/// A destructive confirmation that needs `value` typed first, as the web's `confirmTypeToDelete`.
struct TypeToConfirm: ViewModifier {
    @Binding var isPresented: Bool
    let title: String
    let message: String
    let value: String
    let action: () -> Void

    @State private var typed = ""

    func body(content: Content) -> some View {
        content.alert(Text(verbatim: title), isPresented: $isPresented) {
            TextField(value, text: $typed)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            Button("general.cancel", role: .cancel) { typed = "" }
            Button("general.delete", role: .destructive) {
                typed = ""
                action()
            }
            .disabled(!AdminForms.confirms(typed, value))
        } message: {
            Text(verbatim: "\(message)\n\n\(t("settings.users.confirmTyping", ["value": value]))")
        }
    }
}

extension View {
    func typeToConfirm(isPresented: Binding<Bool>, title: String, message: String, value: String,
                       action: @escaping () -> Void) -> some View {
        modifier(TypeToConfirm(isPresented: isPresented, title: title, message: message, value: value, action: action))
    }
}
