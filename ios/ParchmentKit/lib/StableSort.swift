import Foundation

nonisolated extension Sequence {
    /// Keeps the input order for ties, as JavaScript's `Array.prototype.sort` does.
    public func stableSorted(by less: (Element, Element) -> Bool) -> [Element] {
        enumerated().sorted { less($0.element, $1.element) || (!less($1.element, $0.element) && $0.offset < $1.offset) }.map(\.element)
    }
}
