/// The four transit filters the selector offers, and the Portolan mode classes each one covers
/// (the selector half of the web's `class-groups.ts`).
nonisolated enum TransitClassGroup: String, CaseIterable, Sendable {
    case rail, bus, ferry, other

    static let groupId = "default:group:transit"
    /// The prefix of the ids the filters are stored under, in the layer visibility map.
    static let rowIdPrefix = "portolan:class:"
    /// Portolan's mode classes, in display order.
    static let portolanClasses = ["metro", "tram", "regional", "monorail", "funicular", "cable", "aerial", "ferry", "bus"]

    var rowId: String { Self.rowIdPrefix + rawValue }

    /// Rail sweeps everything on a track; Other is whatever the rest leave, so a new class lands there.
    var members: [String] {
        switch self {
        case .rail: ["metro", "tram", "regional", "monorail", "funicular", "cable"]
        case .bus: ["bus"]
        case .ferry: ["ferry"]
        case .other:
            Self.portolanClasses.filter { cls in
                !([TransitClassGroup.rail, .bus, .ferry].contains { $0.members.contains(cls) })
            }
        }
    }

    /// The per-class visibility the transit renderer takes; every class, every time.
    static func classVisibility(_ groups: [TransitClassGroup: Bool]) -> [String: Bool] {
        var out: [String: Bool] = [:]
        for group in allCases {
            for cls in group.members { out[cls] = groups[group] ?? true }
        }
        return out
    }
}
