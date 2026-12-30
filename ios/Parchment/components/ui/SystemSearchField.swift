import SwiftUI
import UIKit

/// The system search field, as Maps' sidebar and cards have it, with its own clear button.
struct SystemSearchField: UIViewRepresentable {
    @Binding var text: String
    let prompt: String
    /// Follows the field's focus both ways; nil leaves focus to the user.
    var isFocused: Binding<Bool>?
    var onSubmit: () -> Void = {}

    func makeUIView(context: Context) -> UISearchTextField {
        let field = UISearchTextField()
        field.returnKeyType = .search
        field.delegate = context.coordinator
        field.addTarget(context.coordinator, action: #selector(Coordinator.changed(_:)), for: .editingChanged)
        field.setContentHuggingPriority(.defaultLow, for: .horizontal)
        return field
    }

    func updateUIView(_ field: UISearchTextField, context: Context) {
        context.coordinator.parent = self
        if field.text != text { field.text = text }
        field.placeholder = prompt
        // The placeholder alone leaves VoiceOver an unnamed field.
        field.accessibilityLabel = prompt
        guard let isFocused else { return }
        if isFocused.wrappedValue, !field.isFirstResponder {
            DispatchQueue.main.async { field.becomeFirstResponder() }
        } else if !isFocused.wrappedValue, field.isFirstResponder {
            DispatchQueue.main.async { field.resignFirstResponder() }
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator(parent: self) }

    final class Coordinator: NSObject, UITextFieldDelegate {
        var parent: SystemSearchField

        init(parent: SystemSearchField) { self.parent = parent }

        @objc func changed(_ field: UISearchTextField) { parent.text = field.text ?? "" }

        func textFieldDidBeginEditing(_ field: UITextField) {
            if parent.isFocused?.wrappedValue == false { parent.isFocused?.wrappedValue = true }
        }

        func textFieldDidEndEditing(_ field: UITextField) {
            if parent.isFocused?.wrappedValue == true { parent.isFocused?.wrappedValue = false }
        }

        func textFieldShouldReturn(_ field: UITextField) -> Bool {
            parent.onSubmit()
            field.resignFirstResponder()
            return true
        }
    }
}
