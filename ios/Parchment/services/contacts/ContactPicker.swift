import Contacts
import ContactsUI
import UIKit

/// The system contact picker, which needs no Contacts permission: the user picks one postal address.
@MainActor
final class ContactPicker: NSObject {
    struct Pick: Equatable {
        var name: String
        var address: String
    }

    private static var current: ContactPicker?
    private var continuation: CheckedContinuation<Pick?, Never>?

    static func pickAddress() async -> Pick? {
        guard current == nil, let presenter = Frontmost.viewController else { return nil }
        let picker = ContactPicker()
        current = picker
        defer { current = nil }
        return await withCheckedContinuation { continuation in
            picker.continuation = continuation
            let controller = CNContactPickerViewController()
            controller.delegate = picker
            controller.displayedPropertyKeys = [CNContactPostalAddressesKey]
            controller.predicateForEnablingContact = NSPredicate(format: "postalAddresses.@count > 0")
            controller.predicateForSelectionOfProperty = NSPredicate(format: "key == 'postalAddresses'")
            presenter.present(controller, animated: true)
        }
    }

    private func finish(_ pick: Pick?) {
        continuation?.resume(returning: pick)
        continuation = nil
    }
}

extension ContactPicker: CNContactPickerDelegate {
    nonisolated func contactPicker(_ picker: CNContactPickerViewController, didSelect contactProperty: CNContactProperty) {
        let name = CNContactFormatter.string(from: contactProperty.contact, style: .fullName) ?? ""
        let line = (contactProperty.value as? CNPostalAddress).flatMap {
            ContactAddress.line(street: $0.street, city: $0.city, region: $0.state, postcode: $0.postalCode, country: $0.country)
        }
        MainActor.assumeIsolated { finish(line.map { Pick(name: name, address: $0) }) }
    }

    nonisolated func contactPickerDidCancel(_ picker: CNContactPickerViewController) {
        MainActor.assumeIsolated { finish(nil) }
    }
}
