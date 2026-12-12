import Foundation

/// A least-recently-used cache bounded by a total cost (a count when every cost is 1).
public nonisolated struct LRUCache<Key: Hashable, Value> {
    private struct Entry {
        var value: Value
        var cost: Int
        var used: UInt64
    }

    public let capacity: Int
    public private(set) var totalCost = 0
    private var entries: [Key: Entry] = [:]
    private var clock: UInt64 = 0

    public init(capacity: Int) {
        self.capacity = capacity
    }

    public var count: Int { entries.count }

    public func contains(_ key: Key) -> Bool { entries[key] != nil }

    /// Reads and marks used.
    public mutating func value(for key: Key) -> Value? {
        guard entries[key] != nil else { return nil }
        clock += 1
        entries[key]!.used = clock
        return entries[key]!.value
    }

    /// Inserts, evicting the least recently used entries until it fits. Returns the evicted keys.
    @discardableResult
    public mutating func insert(_ value: Value, for key: Key, cost: Int = 1) -> [Key] {
        clock += 1
        if let old = entries[key] { totalCost -= old.cost }
        entries[key] = Entry(value: value, cost: cost, used: clock)
        totalCost += cost
        var evicted: [Key] = []
        while totalCost > capacity, let oldest = entries.filter({ $0.key != key }).min(by: { $0.value.used < $1.value.used }) {
            entries[oldest.key] = nil
            totalCost -= oldest.value.cost
            evicted.append(oldest.key)
        }
        return evicted
    }

    @discardableResult
    public mutating func remove(_ key: Key) -> Value? {
        guard let entry = entries.removeValue(forKey: key) else { return nil }
        totalCost -= entry.cost
        return entry.value
    }

    public mutating func removeAll() {
        entries = [:]
        totalCost = 0
    }

    /// Keys, least recently used first.
    public var keysByAge: [Key] {
        entries.sorted { $0.value.used < $1.value.used }.map(\.key)
    }
}
