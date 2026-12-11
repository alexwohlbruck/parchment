import Foundation

/// The label glyphs areas draw offline: the web's seven ranges (`GLYPH_RANGES`) for every map style's font stacks,
/// saved once per device under `offline/glyphs/` and answered by the asset transform. The engine's own glyph download
/// asks for every non-ideographic range of every stack, which the web host rate-limits.
final class OfflineGlyphs {
    static let shared = OfflineGlyphs()
    private static let concurrency = 4

    nonisolated static var root: URL { OfflineFiles.root.appending(path: "glyphs", directoryHint: .isDirectory) }

    private var running: Task<Void, Never>?

    /// The saved copy of a glyph URL under one of the web origins, if there is one.
    nonisolated static func localFile(for url: URL, origins: [URL]) -> URL? {
        guard origins.contains(where: { $0.host() == url.host() }) else { return nil }
        let parts = url.path(percentEncoded: false).split(separator: "/")
        guard parts.count == 3, parts[0] == "fonts" else { return nil }
        let file = root.appending(path: String(parts[1])).appending(path: String(parts[2]))
        return FileManager.default.fileExists(atPath: file.path(percentEncoded: false)) ? file : nil
    }

    /// Fetches the ranges no copy has yet. A range the host doesn't have is saved empty, so it isn't asked for again.
    func ensure(template: String?, fontstacks: [String], bundled: BasemapCache) {
        guard let template, running == nil else { return }
        let files = fontstacks.flatMap { stack in
            LayerOptions.glyphRanges.map { (stack: stack, range: "\($0)-\($0 + 255)") }
        }.filter { item in
            bundled.localFile("fonts/\(item.stack)/\(item.range).pbf") == nil
                && !FileManager.default.fileExists(atPath: Self.root.appending(path: item.stack).appending(path: "\(item.range).pbf").path(percentEncoded: false))
        }
        guard !files.isEmpty else { return }
        running = Task {
            await withTaskGroup(of: Void.self) { group in
                var pending = files.makeIterator()
                for _ in 0..<Self.concurrency {
                    guard let item = pending.next() else { break }
                    group.addTask { await Self.fetch(template, item.stack, item.range) }
                }
                while await group.next() != nil {
                    guard let item = pending.next() else { continue }
                    group.addTask { await Self.fetch(template, item.stack, item.range) }
                }
            }
            running = nil
        }
    }

    nonisolated private static func fetch(_ template: String, _ stack: String, _ range: String) async {
        let path = template.replacingOccurrences(of: "{fontstack}", with: stack.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? stack)
            .replacingOccurrences(of: "{range}", with: range)
        guard let url = URL(string: path), let (data, response) = try? await URLSession.shared.data(from: url),
              let http = response as? HTTPURLResponse
        else { return }
        guard http.statusCode == 200 || http.statusCode == 404 else { return }
        let isGlyphs = http.statusCode == 200 && !(http.value(forHTTPHeaderField: "Content-Type") ?? "").contains("text/html")
        try? OfflineFiles.write(isGlyphs ? data : Data(), to: root.appending(path: stack).appending(path: "\(range).pbf"))
    }

    func removeAll() {
        running?.cancel()
        running = nil
        OfflineFiles.remove(Self.root)
    }
}
