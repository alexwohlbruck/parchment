import CoreGraphics

/// Which of the app's own map features become VoiceOver elements over the canvas, and in what order (24a).
nonisolated enum MapFeatureElements {
    static let cap = 30
    /// Each element's square, the minimum touch target.
    static let size: CGFloat = 44

    /// Reading order: the selected place, the trip's stops, then results, saved places and recents.
    enum Kind: Int, Comparable, Sendable {
        case selected, stop, result, saved, recent

        static func < (a: Kind, b: Kind) -> Bool { a.rawValue < b.rawValue }
    }

    struct Candidate: Equatable, Sendable {
        var kind: Kind
        /// The same place drawn twice (a result that is also saved) is read once, as its first kind.
        var key: String
        /// Position within its own list, which sets the order among its kind.
        var index: Int
        var point: CGPoint
    }

    /// The visible candidates, at most `cap`: the selected place and the stops always, then the rest nearest the
    /// centre, each kind in its own list's order.
    static func ordered(_ candidates: [Candidate], viewport: CGRect, cap: Int = cap) -> [Candidate] {
        var seen = Set<String>()
        let visible = candidates
            .filter { viewport.contains($0.point) }
            .sorted { ($0.kind, $0.index) < ($1.kind, $1.index) }
            .filter { seen.insert($0.key).inserted }
        let pinned = visible.filter { $0.kind <= .stop }
        let center = CGPoint(x: viewport.midX, y: viewport.midY)
        let rest = visible.filter { $0.kind > .stop }
            .sorted { distance($0.point, center) < distance($1.point, center) }
            .prefix(max(0, cap - pinned.count))
            .sorted { ($0.kind, $0.index) < ($1.kind, $1.index) }
        return Array((pinned + rest).prefix(cap))
    }

    private static func distance(_ a: CGPoint, _ b: CGPoint) -> CGFloat {
        hypot(a.x - b.x, a.y - b.y)
    }

    /// A third of the viewport per pan action, as screen offsets from the centre.
    enum Pan: CaseIterable, Sendable {
        case north, south, east, west

        func offset(in size: CGSize) -> CGVector {
            switch self {
            case .north: CGVector(dx: 0, dy: -size.height / 3)
            case .south: CGVector(dx: 0, dy: size.height / 3)
            case .east: CGVector(dx: size.width / 3, dy: 0)
            case .west: CGVector(dx: -size.width / 3, dy: 0)
            }
        }

        var labelKey: String {
            switch self {
            case .north: "map.controls.panNorth"
            case .south: "map.controls.panSouth"
            case .east: "map.controls.panEast"
            case .west: "map.controls.panWest"
            }
        }
    }

    /// "Name, Category, 0.4 mi": the row's own text, empty parts left out.
    static func label(_ parts: [String?]) -> String {
        parts.compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }.joined(separator: ", ")
    }
}
