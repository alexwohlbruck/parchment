import Foundation

/// The key's text in the app's language, formatted as the web's `t()`. Falls back to the development language, then to the key.
public nonisolated func t(_ key: String, _ args: [String: Any] = [:], count: Int? = nil) -> String {
    I18n.translate(key, named: args, count: count)
}

public nonisolated func t(_ key: String, _ list: [Any], count: Int? = nil) -> String {
    I18n.translate(key, list: list, count: count)
}

public nonisolated enum I18n {
    private static let fallbackBundle = Bundle.main.developmentLocalization
        .flatMap { Bundle.main.path(forResource: $0, ofType: "lproj") }
        .flatMap(Bundle.init(path:))

    public static func translate(_ key: String, named: [String: Any] = [:], list: [Any] = [], count: Int? = nil, bundle: Bundle = .main) -> String {
        for bundle in [bundle, fallbackBundle].compactMap({ $0 }) {
            guard let value = Localized.string(key, bundle: bundle) else { continue }
            return MessageFormat.format(value, named: named, list: list, count: count) { Localized.string($0, bundle: bundle) }
        }
        return key
    }
}
