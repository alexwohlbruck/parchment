import Foundation

/// Port of `createSseParser`: cuts a Server-Sent Events byte stream into the data payloads of its frames. Bytes are
/// buffered, so a frame or a multi-byte character split across reads carries over.
nonisolated struct SseParser {
    private var buffer: [UInt8] = []

    /// The payloads of every frame now whole.
    mutating func feed(_ bytes: some Sequence<UInt8>) -> [Data] {
        buffer.append(contentsOf: bytes)
        var payloads: [Data] = []
        while let end = boundary() {
            let frame = buffer[..<end.start]
            buffer.removeFirst(end.end)
            let text = String(decoding: frame, as: UTF8.self)
            let data = text.split(separator: "\n", omittingEmptySubsequences: false)
                .map { $0.hasSuffix("\r") ? $0.dropLast() : $0 }
                .filter { $0.hasPrefix("data:") }
                .map { line -> Substring in
                    let value = line.dropFirst(5)
                    return value.first == " " ? value.dropFirst() : value
                }
                .joined(separator: "\n")
            if !data.isEmpty { payloads.append(Data(data.utf8)) }
        }
        return payloads
    }

    /// The first blank line: `\n\n`, or `\r\n\r\n`.
    private func boundary() -> (start: Int, end: Int)? {
        guard buffer.count >= 2 else { return nil }
        for index in 0..<(buffer.count - 1) where buffer[index] == 0x0A {
            if buffer[index + 1] == 0x0A { return (index, index + 2) }
            if index + 2 < buffer.count, buffer[index + 1] == 0x0D, buffer[index + 2] == 0x0A { return (index, index + 3) }
        }
        return nil
    }

    /// Each whole frame decoded; one that won't decode is skipped rather than failing the question.
    static func events(_ payloads: [Data]) -> [AskEvent] {
        payloads.compactMap { try? JSONDecoder().decode(AskEvent.self, from: $0) }
    }
}
