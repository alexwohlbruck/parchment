import Foundation

public nonisolated enum Localized {
    /// The key's text in the app's language, or nil when the app has no translation for it, as the web's `te`.
    public static func string(_ key: String, bundle: Bundle = .main) -> String? {
        let missing = "\u{0}"
        let text = bundle.localizedString(forKey: key, value: missing, table: nil)
        return text == missing ? nil : text
    }
}
