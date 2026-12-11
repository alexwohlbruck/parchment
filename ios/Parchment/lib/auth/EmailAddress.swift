import Foundation

enum EmailAddress {
    /// One "@", a dotted domain and no whitespace: the shape zod's `email()` accepts on the web.
    nonisolated static func isValid(_ text: String) -> Bool {
        let email = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let pattern = /^[A-Za-z0-9!#$%&'*+\/=?^_`{|}~.-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}$/
        guard (try? pattern.wholeMatch(in: email)) != nil else { return false }
        let local = email.prefix { $0 != "@" }
        return !local.hasPrefix(".") && !local.hasSuffix(".") && !local.contains("..")
    }
}
