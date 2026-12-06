/// Port of `web/src/lib/command/chip-rows.ts`: deals chips alternately into two rows so the leading ones lead both.
nonisolated enum ChipRows {
    static func rows<T>(_ items: [T]) -> [[T]] {
        if items.count <= 2 { return [items] }
        var rows: [[T]] = [[], []]
        for (index, item) in items.enumerated() { rows[index % 2].append(item) }
        return rows
    }
}
