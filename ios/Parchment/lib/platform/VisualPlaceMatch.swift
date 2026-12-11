import Foundation
import ParchmentKit

/// Which saved places a camera or screenshot search names. Visual Intelligence describes what it sees as labels
/// ("Blue Bottle Coffee", "cafe"); a place matches when a label names it or one of its collections.
nonisolated enum VisualPlaceMatch {
    static let limit = 10

    static func places(_ places: [PlaceEntity], labels: [String]) -> [PlaceEntity] {
        let wanted = labels.map(fold).filter { $0.count >= 3 }
        guard !wanted.isEmpty else { return [] }
        let scored = places.compactMap { place -> (PlaceEntity, Int)? in
            let name = fold(place.name)
            let collections = place.collections.map(fold)
            let score = wanted.reduce(0) { total, label in
                if label == name { return total + 4 }
                if name.contains(label) || label.contains(name) { return total + 2 }
                return total + (collections.contains(label) ? 1 : 0)
            }
            return score > 0 ? (place, score) : nil
        }
        return scored.enumerated()
            .sorted { $0.element.1 != $1.element.1 ? $0.element.1 > $1.element.1 : $0.offset < $1.offset }
            .prefix(limit).map(\.element.0)
    }

    private static func fold(_ text: String) -> String {
        text.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil).trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
