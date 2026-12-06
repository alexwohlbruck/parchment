import CryptoKit
import Foundation

/// The seed as 24 BIP-39 words (`recovery-words.ts`): 256 bits of entropy plus an 8-bit checksum, split
/// into 11-bit indices into the English list.
nonisolated enum RecoveryWords {
    static let count = 24

    enum Problem: Error, Equatable {
        case oldKey
        case unknownWord(String)
        case wordCount
        case checksum
    }

    /// From `@scure/bip39`'s English list, exported by `scripts/export-native-assets.ts`.
    static let wordlist: [String] = {
        guard let url = Bundle.main.url(forResource: "bip39-english", withExtension: "txt"),
              let text = try? String(contentsOf: url, encoding: .utf8)
        else { return [] }
        return text.split(separator: "\n").map(String.init)
    }()

    private static let index: [String: Int] = Dictionary(uniqueKeysWithValues: wordlist.enumerated().map { ($1, $0) })

    static func words(seed: Data) -> [String] {
        let bits = seed.flatMap(bits) + bits(checksumByte(seed)).prefix(seed.count / 4)
        return stride(from: 0, to: bits.count, by: 11).map { start in
            wordlist[bits[start..<start + 11].reduce(0) { $0 << 1 | ($1 ? 1 : 0) }]
        }
    }

    /// Numbering, commas and line breaks fall away; the first problem found is the one reported.
    static func parse(_ input: String) throws -> Data {
        let compact = input.filter { !$0.isWhitespace }
        if compact.wholeMatch(of: /[A-Za-z0-9+\/]{43}=/) != nil { throw Problem.oldKey }
        let words = input.lowercased().split { !("a"..."z").contains($0) }.map(String.init)
        if let unknown = words.first(where: { index[$0] == nil }) { throw Problem.unknownWord(unknown) }
        guard words.count == count else { throw Problem.wordCount }

        let bits = words.flatMap { word in (0..<11).reversed().map { index[word]! >> $0 & 1 == 1 } }
        let entropy = Data(stride(from: 0, to: 256, by: 8).map { start in
            bits[start..<start + 8].reduce(UInt8(0)) { $0 << 1 | ($1 ? 1 : 0) }
        })
        guard Array(bits[256...]) == Array(self.bits(checksumByte(entropy))) else { throw Problem.checksum }
        return entropy
    }

    static func same(typed: String, word: String) -> Bool {
        typed.trimmingCharacters(in: .whitespaces).lowercased() == word
    }

    private static func checksumByte(_ entropy: Data) -> UInt8 {
        Array(SHA256.hash(data: entropy))[0]
    }

    private static func bits(_ byte: UInt8) -> [Bool] {
        (0..<8).reversed().map { byte >> $0 & 1 == 1 }
    }
}
