import Foundation
import Testing
@testable import Parchment

struct CompiledCachePruneTests {
    private let root = URL.temporaryDirectory.appending(path: "prune-\(UUID().uuidString)")
    private var cache: URL { root.appending(path: "cache") }
    private var record: URL { root.appending(path: "voices/compiled-path") }

    init() throws {
        try FileManager.default.createDirectory(at: record.deletingLastPathComponent(), withIntermediateDirectories: true)
        try fill()
    }

    private func fill() throws {
        try FileManager.default.createDirectory(at: cache, withIntermediateDirectories: true)
        try Data(count: 1_000).write(to: cache.appending(path: "bundle"))
    }

    private func kept(path: String, limit: Int64 = 1_000_000) -> Bool {
        NeuralSpeech.pruneCompiledCache(cache, record: record, path: path, limit: limit)
        return FileManager.default.fileExists(atPath: cache.path)
    }

    @Test func keepsTheCacheWhileTheModelsStayPut() throws {
        #expect(!kept(path: "/a"))
        try fill()
        #expect(kept(path: "/a"))
    }

    @Test func emptiesTheCacheOnceTheModelsMove() throws {
        _ = kept(path: "/a")
        try fill()
        #expect(!kept(path: "/b"))
        #expect((try? String(contentsOf: record, encoding: .utf8)) == "/b")
    }

    @Test func emptiesTheCachePastItsLimit() throws {
        _ = kept(path: "/a")
        try fill()
        #expect(!kept(path: "/a", limit: 10))
    }
}

/// Runs the downloaded Kokoro model, so it skips on a device or simulator that hasn't installed the voices.
@Suite(.serialized, .enabled(if: NeuralSpeech.isInstalled))
struct NeuralVoiceCacheTests {
    private static let prompts: [String] = {
        let turns = ["Turn left onto", "Turn right onto", "Keep left to stay on", "Bear right onto", "Make a U-turn on"]
        let streets = ["Main Street", "the Interstate 85 North ramp", "Elm", "Martin Luther King Junior Boulevard",
                       "Oak Avenue toward downtown", "Fifth", "Central Avenue", "the roundabout exit for Park Road",
                       "Tryon Street", "Independence Boulevard East"]
        let distances = ["", "In 300 feet, ", "In a quarter mile, ", "In 2 miles, then continue for 4 miles, "]
        return (0..<50).map { index in
            let distance = distances[index % distances.count]
            let turn = turns[index % turns.count]
            return distance + (distance.isEmpty ? turn : turn.lowercased()) + " " + streets[(index / 5) % streets.count]
        }
    }()

    private static func cacheEntries() -> (models: Int, bytes: Int) {
        let files = FileManager.default.enumerator(at: NeuralSpeech.compiledCache, includingPropertiesForKeys: [.fileSizeKey])
        var models = 0, bytes = 0
        while let url = files?.nextObject() as? URL {
            if url.lastPathComponent == "model.milhash" { models += 1 }
            bytes += (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        }
        return (models, bytes)
    }

    @Test func fiftyDifferentPromptsReuseOneCompiledSet() async throws {
        let speech = NeuralSpeech()
        let coldStart = ContinuousClock.now
        _ = try #require(await speech.audio(Self.prompts[0], voice: "af_heart", speed: 1))
        let cold = ContinuousClock.now - coldStart
        let loaded = Self.cacheEntries()
        var slowest: Duration = .zero
        var prepared: Duration = .zero
        for (index, prompt) in Self.prompts.dropFirst().enumerated() {
            let ahead = index.isMultiple(of: 2)
            if ahead {
                await speech.prepare(prompt, voice: "af_heart", speed: 1)
                try await Task.sleep(for: .seconds(1.5))
            }
            let start = ContinuousClock.now
            let audio = await speech.audio(prompt, voice: "af_heart", speed: 1)
            let elapsed = ContinuousClock.now - start
            if ahead { prepared = max(prepared, elapsed) } else { slowest = max(slowest, elapsed) }
            #expect((audio?.count ?? 0) > 44)
        }
        let after = Self.cacheEntries()
        await speech.unload()
        print("e5 cache loaded \(loaded) after \(after); cold \(cold), slowest \(slowest), slowest prepared \(prepared)")
        #expect(after.models <= 20)
        #expect(after.models - loaded.models <= 2)
        #expect(after.bytes - loaded.bytes < 20_000_000)
        #expect(prepared < .milliseconds(100))
    }
}
