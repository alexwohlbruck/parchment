import ParchmentKit
/// The web's `sync-scope.ts` over JSON values; nil is an absent value.
nonisolated enum SyncScope {
    /// `target` with the value at each dot path taken from `source`; an empty path takes all of `source`.
    static func overlayPaths(_ target: JSONValue?, _ source: JSONValue?, paths: [String]) -> JSONValue? {
        paths.reduce(target) { result, path in
            guard !path.isEmpty else { return source }
            let keys = path.split(separator: ".").map(String.init)
            return withValue(at: keys, in: result, value(at: keys, in: source))
        }
    }

    /// Paths below `prefix` named by `keys`, relative to it; `""` when `prefix` itself is named.
    static func pathsUnder(_ keys: [String], prefix: String) -> [String] {
        keys.compactMap { key in
            if key == prefix { return "" }
            return key.hasPrefix(prefix + ".") ? String(key.dropFirst(prefix.count + 1)) : nil
        }
    }

    /// Deep equality, ignoring key order.
    static func sameValue(_ a: JSONValue?, _ b: JSONValue?) -> Bool {
        a == b
    }

    private static func value(at keys: [String], in source: JSONValue?) -> JSONValue? {
        keys.reduce(source) { node, key in node?[key] }
    }

    private static func withValue(at keys: [String], in target: JSONValue?, _ value: JSONValue?) -> JSONValue {
        var object = target?.objectValue ?? [:]
        let key = keys[0]
        let next = keys.count > 1 ? withValue(at: Array(keys.dropFirst()), in: object[key], value) : value
        object[key] = next
        return .object(object)
    }
}
