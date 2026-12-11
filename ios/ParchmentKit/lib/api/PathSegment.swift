import Foundation

extension String {
    /// The string as one URL path segment, with `/` and `?` escaped.
    public nonisolated var pathEscaped: String {
        addingPercentEncoding(withAllowedCharacters: .urlPathAllowed.subtracting(CharacterSet(charactersIn: "/?"))) ?? self
    }
}
