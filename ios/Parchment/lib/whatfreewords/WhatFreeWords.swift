import Foundation
import ParchmentKit

/// Three-word addresses computed on the device: a port of `server/src/lib/whatfreewords/index.ts`, itself a port of
/// WhatFreeWords, a compatible reimplementation of the what3words grid. English only.
nonisolated struct WhatFreeWords: Sendable {
    /// One run of cells on a grid row.
    struct Region: Equatable, Sendable {
        var x: Int
        var y: Int
        var length: Int
        /// The first square number in the run.
        var start: Int
    }

    /// Grid rows: 1/24° each, pole to pole.
    private static let rows = 4320
    /// Squares along a cell's latitude.
    private static let cellHeight = 1546

    private let words: [String]
    private let wordIndex: [String: Int]
    private let regions: [Region]
    private let byRow: [[Region]]

    init(words: [String], regions: [Region]) {
        self.words = words
        self.regions = regions
        wordIndex = Dictionary(words.enumerated().map { ($1, $0) }, uniquingKeysWith: { first, _ in first })
        var byRow = Array(repeating: [Region](), count: Self.rows)
        for region in regions where region.y >= 0 && region.y < Self.rows { byRow[region.y].append(region) }
        self.byRow = byRow.map { $0.sorted { $0.x < $1.x } }
    }

    /// Square columns per cell at row `y`, narrowing toward the poles.
    private static func cellWidth(_ y: Int) -> Int {
        max(1, Int((Double(cellHeight) * sin((Double(y) + 0.5) / 24 * .pi / 180)).rounded(.down)))
    }

    /// The region table as the server's README encodes it: a count, then varint columns of zigzag row deltas,
    /// zigzag gaps from the previous run's end, and run lengths. Square numbers accumulate in table order.
    static func decodeRegions(_ bytes: [UInt8]) -> [Region] {
        var position = 0
        func read() -> Int {
            var value = 0
            var shift = 0
            while position < bytes.count {
                let byte = bytes[position]
                position += 1
                value |= Int(byte & 127) << shift
                if byte < 128 { break }
                shift += 7
            }
            return value
        }
        func unzigzag(_ value: Int) -> Int { value % 2 == 1 ? -(value + 1) / 2 : value / 2 }

        let count = read()
        let dy = (0..<count).map { _ in read() }
        let gap = (0..<count).map { _ in read() }
        let length = (0..<count).map { _ in read() }

        var regions: [Region] = []
        regions.reserveCapacity(count)
        var x = 0, y = 0, start = 0
        for i in 0..<count {
            y += unzigzag(dy[i])
            x += unzigzag(gap[i])
            regions.append(Region(x: x, y: y, length: length[i], start: start))
            start += length[i] * cellWidth(y) * cellHeight
            x += length[i]
        }
        return regions
    }

    /// Blocks of square numbers, each permuted by a multiplication modulo its size: start, size, forward, inverse.
    private static let shuffleBlocks: [(start: UInt64, size: UInt64, forward: UInt64, inverse: UInt64)] = [
        (0, 15_625_000_000, 9_401_181_441, 12_459_868_161),
        (15_625_000_000, 109_375_000_000, 87_526_181_441, 12_459_868_161),
        (125_000_000_000, 296_875_000_000, 118_776_181_441, 184_334_868_161),
        (421_875_000_000, 578_125_000_000, 525_026_181_441, 418_709_868_161),
        (1_000_000_000_000, 953_125_000_000, 337_526_181_441, 840_584_868_161),
        (1_953_125_000_000, 1_421_875_000_000, 1_400_026_181_441, 668_709_868_161),
        (3_375_000_000_000, 1_984_375_000_000, 1_790_651_181_441, 59_334_868_161),
        (5_359_375_000_000, 2_640_625_000_000, 2_618_776_181_441, 59_334_868_161),
        (8_000_000_000_000, 3_390_625_000_000, 2_275_026_181_441, 778_084_868_161),
        (11_390_625_000_000, 4_234_375_000_000, 228_151_181_441, 1_934_334_868_161),
        (15_625_000_000_000, 5_171_875_000_000, 1_228_151_181_441, 3_934_334_868_161),
        (20_796_875_000_000, 6_203_125_000_000, 2_673_590_513_073, 1_560_207_133_137),
        (27_000_000_000_000, 7_328_125_000_000, 2_275_026_181_441, 1_434_334_868_161),
        (34_328_125_000_000, 8_546_875_000_000, 7_962_526_181_441, 1_949_959_868_161),
        (42_875_000_000_000, 9_859_375_000_000, 1_587_526_181_441, 403_084_868_161),
        (52_734_375_000_000, 11_265_625_000_000, 11_025_026_181_441, 7_778_084_868_161),
    ]

    private static func shuffle(_ value: Int, inverse: Bool) -> Int? {
        guard value >= 0 else { return nil }
        let v = UInt64(value)
        for block in shuffleBlocks where v >= block.start && v < block.start + block.size {
            let product = (v - block.start).multipliedFullWidth(by: inverse ? block.inverse : block.forward)
            let remainder = block.size.dividingFullWidth((product.high, product.low)).remainder
            return Int(remainder + block.start)
        }
        return nil
    }

    private func cellStart(x: Int, y: Int) -> Int? {
        guard y >= 0, y < byRow.count else { return nil }
        let row = byRow[y]
        var lo = 0, hi = row.count
        while lo < hi {
            let mid = (lo + hi) / 2
            let region = row[mid]
            if x >= region.x && x < region.x + region.length {
                return region.start + (x - region.x) * Self.cellWidth(y) * Self.cellHeight
            }
            if x < region.x { hi = mid } else { lo = mid + 1 }
        }
        return nil
    }

    private func cell(of n: Int) -> (x: Int, y: Int, start: Int)? {
        var lo = 0, hi = regions.count
        while lo < hi {
            let mid = (lo + hi) / 2
            let region = regions[mid]
            let size = Self.cellWidth(region.y) * Self.cellHeight
            if n >= region.start && n < region.start + region.length * size {
                let i = (n - region.start) / size
                return (region.x + i, region.y, region.start + i * size)
            }
            if n < region.start { hi = mid } else { lo = mid + 1 }
        }
        return nil
    }

    /// A square's number spread over three word indices, shell by shell.
    private static func indices(_ m: Int) -> (Int, Int, Int) {
        var l = Int(cbrt(Double(m)))
        while (l + 1) * (l + 1) * (l + 1) <= m { l += 1 }
        while l * l * l > m { l -= 1 }
        let l2 = l * l, l3 = l2 * l
        if m < l3 + l2 + 2 * l + 1 {
            let r = m - l3
            return (l, r / (l + 1), r % (l + 1))
        }
        if m < l3 + 2 * l2 + 3 * l + 1 {
            let r = m - (l3 + l2 + 2 * l + 1)
            return (r / (l + 1), l, r % (l + 1))
        }
        let r = m - (l3 + 2 * l2 + 3 * l + 1)
        return (r / l, r % l, l)
    }

    private static func number(_ i: Int, _ j: Int, _ k: Int) -> Int {
        let l = max(i, j, k), l2 = l * l, l3 = l2 * l
        if i == l { return l3 + (l + 1) * j + k }
        if j == l { return l3 + l2 + 2 * l + 1 + (l + 1) * i + k }
        return l3 + 2 * l2 + 3 * l + 1 + l * i + j
    }

    private static func fraction(_ value: Double) -> Double { value - value.rounded(.down) }

    /// `filled.count.soap`, or nil where the grid has no square.
    func words(lat: Double, lng: Double) -> String? {
        guard abs(lat) <= 90, abs(lng) <= 180 else { return nil }
        let column = Int(((lng + 180) * 24).rounded(.down))
        let row = Int(((lat + 90) * 24).rounded(.down))
        let x = Int((Double(Self.cellWidth(row)) * Self.fraction((lng + 180) * 24)).rounded(.down))
        let y = Int((Double(Self.cellHeight) * Self.fraction((lat + 90) * 24)).rounded(.down))
        guard let start = cellStart(x: column, y: row),
              let m = Self.shuffle(start + x * Self.cellHeight + y, inverse: false)
        else { return nil }
        let (i, j, k) = Self.indices(m)
        guard [i, j, k].allSatisfy({ $0 < words.count }) else { return nil }
        return "\(words[i]).\(words[j]).\(words[k])"
    }

    /// The centre of the square, or nil for words not on the list.
    func coordinates(_ address: String) -> Coordinates? {
        let parts = address.lowercased().split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 3 else { return nil }
        let indices = parts.compactMap { wordIndex[String($0)] }
        guard indices.count == 3, let n = Self.shuffle(Self.number(indices[0], indices[1], indices[2]), inverse: true),
              let cell = cell(of: n)
        else { return nil }
        let offset = n - cell.start
        let x = offset / Self.cellHeight
        let y = offset - x * Self.cellHeight
        let lat = (Double(cell.y) + (Double(y) + 0.5) / Double(Self.cellHeight)) / 24 - 90
        let lng = (Double(cell.x) + (Double(x) + 0.5) / Double(Self.cellWidth(cell.y))) / 24 - 180
        // `Math.round`, which rounds halves up.
        let round = { (value: Double) in (value * 1e6 + 0.5).rounded(.down) / 1e6 }
        return Coordinates(lat: round(lat), lng: round(lng))
    }
}
