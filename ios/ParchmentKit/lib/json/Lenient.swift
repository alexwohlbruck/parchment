import Foundation

/// Decodes to nil instead of failing, so one bad element doesn't sink its collection.
public nonisolated struct LenientElement<Wrapped: Decodable>: Decodable {
    public let value: Wrapped?

    public init(from decoder: Decoder) throws {
        value = try? Wrapped(from: decoder)
    }
}

extension KeyedDecodingContainer {
    public nonisolated func lenient<T: Decodable>(_ type: T.Type, _ key: Key) -> T? {
        (try? decodeIfPresent(type, forKey: key)) ?? nil
    }

    public nonisolated func lenientArray<T: Decodable>(_ type: T.Type, _ key: Key) -> [T] {
        lenient([LenientElement<T>].self, key)?.compactMap(\.value) ?? []
    }
}
