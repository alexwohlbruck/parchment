import Foundation

/// What a new offline area is called: the smallest town-like area around its centre, made unique among the saved ones.
public nonisolated enum OfflineAreaName {
    public struct Container: Equatable, Sendable {
        public var name: String
        public var placeType: String?

        public init(name: String, placeType: String?) {
            self.name = name
            self.placeType = placeType
        }
    }

    /// The server's English preset names for neighbourhoods, suburbs and towns.
    static let settlements: Set<String> = ["neighborhood", "neighbourhood", "suburb", "quarter", "borough", "hamlet", "village", "town", "city"]

    /// `containers` run most specific first, as the server lists them; the address is the fallback.
    public static func pick(containers: [Container], neighborhood: String?, locality: String?, region: String?) -> String? {
        let settlement = containers.first { settlements.contains($0.placeType?.lowercased() ?? "") && !$0.name.isEmpty }
        return settlement?.name ?? [neighborhood, locality, region].compactMap { $0?.nilIfEmpty }.first
    }

    /// `name`, else `name · dated`, else that with a count, whichever no saved area uses yet.
    public static func unique(_ name: String, among taken: [String], dated: String) -> String {
        let used = Set(taken)
        guard used.contains(name) else { return name }
        let withDate = "\(name) · \(dated)"
        guard used.contains(withDate) else { return withDate }
        return (2...).lazy.map { "\(withDate) · \($0)" }.first { !used.contains($0) }!
    }
}
