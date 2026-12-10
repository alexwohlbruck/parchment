import Foundation
import Network
import NeuralVoices
import os

/// The app's own natural voices: Kokoro-82M (Apache-2.0) through FluidAudio's Core ML port, with lexicon and model
/// pronunciation instead of espeak-ng. The model downloads once into Application Support and then runs offline;
/// English and Spanish share it.
actor NeuralSpeech {
    static let shared = NeuralSpeech()

    static let catalog: [NeuralVoice] = [
        NeuralVoice(id: "af_heart", name: "Heart", language: "en-US", gender: "female"),
        NeuralVoice(id: "am_michael", name: "Michael", language: "en-US", gender: "male"),
        NeuralVoice(id: "bf_emma", name: "Emma", language: "en-GB", gender: "female"),
        NeuralVoice(id: "ef_dora", name: "Dora", language: "es-ES", gender: "female"),
        NeuralVoice(id: "em_alex", name: "Alex", language: "es-ES", gender: "male"),
    ]

    /// What the first download costs: the Core ML stages for short prompts, the pronunciation assets and the voices.
    static let downloadBytes: Int64 = 155_000_000

    private static let unloadAfter: Duration = .seconds(120)
    private static let cacheLimit = 12
    /// One language's compiled set is about 345 MB.
    static let compiledCacheLimit: Int64 = 1_500_000_000

    private struct Key: Hashable {
        var text: String
        var voice: String
        var speed: Double
    }

    private var managers: [KokoroAneVariant: KokoroAneManager] = [:]
    private var loading: [KokoroAneVariant: Task<KokoroAneManager, Error>] = [:]
    private var rendered: [Key: Task<Data?, Never>] = [:]
    private var order: [Key] = []
    private var idle: Task<Void, Never>?
    private var pruned = false

    init() {
        Task { await self.pruneOnce() }
    }

    nonisolated static var directory: URL {
        URL.applicationSupportDirectory.appending(path: "neural-voices", directoryHint: .isDirectory)
    }

    private nonisolated static var marker: URL { directory.appending(path: "ready-kokoro-v3") }

    /// Core ML's compiled-model cache, which keys each bundle by the model's absolute path.
    nonisolated static var compiledCache: URL {
        URL.cachesDirectory.appending(path: Bundle.main.bundleIdentifier ?? "app.parchment")
            .appending(path: "com.apple.e5rt.e5bundlecache", directoryHint: .isDirectory)
    }

    private nonisolated static var compiledPathRecord: URL { directory.appending(path: "compiled-path") }

    /// Empties `cache` when the models have moved since it was filled, as every install moves the app's container
    /// and orphans the old bundles, or when it has grown past `limit`. Records `path` for the next launch.
    nonisolated static func pruneCompiledCache(_ cache: URL, record: URL, path: String, limit: Int64) {
        let recorded = try? String(contentsOf: record, encoding: .utf8)
        if recorded != path || size(of: cache) > limit { try? FileManager.default.removeItem(at: cache) }
        guard FileManager.default.fileExists(atPath: record.deletingLastPathComponent().path) else { return }
        try? path.write(to: record, atomically: true, encoding: .utf8)
    }

    private nonisolated static func size(of folder: URL) -> Int64 {
        let files = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: [.totalFileAllocatedSizeKey])
        var total: Int64 = 0
        while let url = files?.nextObject() as? URL {
            total += Int64((try? url.resourceValues(forKeys: [.totalFileAllocatedSizeKey]).totalFileAllocatedSize) ?? 0)
        }
        return total
    }

    /// Runs before any model loads, so Core ML never writes into a cache being deleted.
    private func pruneOnce() {
        guard !pruned else { return }
        prune()
    }

    private func prune() {
        pruned = true
        Self.pruneCompiledCache(Self.compiledCache, record: Self.compiledPathRecord, path: Self.directory.path,
                                limit: Self.compiledCacheLimit)
    }

    nonisolated static var isInstalled: Bool { FileManager.default.fileExists(atPath: marker.path) }

    /// The voices that can speak right now: all of them once the model is on the device, none before.
    nonisolated static func installed() -> [NeuralVoice] { isInstalled ? catalog : [] }

    /// Whether the device is on Wi-Fi or another connection that isn't metered or in Low Data Mode.
    nonisolated static func onUnmeteredNetwork() async -> Bool {
        await withCheckedContinuation { continuation in
            let monitor = NWPathMonitor()
            let answered = OSAllocatedUnfairLock(initialState: false)
            monitor.pathUpdateHandler = { path in
                guard answered.withLock({ done in defer { done = true }; return !done }) else { return }
                monitor.cancel()
                continuation.resume(returning: path.status == .satisfied && !path.isExpensive && !path.isConstrained)
            }
            monitor.start(queue: .global(qos: .utility))
        }
    }

    /// Downloads and compiles the model and every voice, so guidance never waits on the network for it.
    func install() async throws {
        try FileManager.default.createDirectory(at: Self.directory, withIntermediateDirectories: true)
        var folder = Self.directory
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? folder.setResourceValues(values)
        prune()
        for variant in [KokoroAneVariant.english, .spanish] {
            let voices = Self.catalog.filter { Self.variant($0.language) == variant }.map(\.id)
            let manager = Self.manager(variant)
            try await manager.initialize(preloadVoices: Set(voices))
            await manager.cleanup()
        }
        removeSources()
        FileManager.default.createFile(atPath: Self.marker.path, contents: nil)
    }

    /// Once compiled, the Core ML sources are only needed to recompile, which re-downloads them; dropping them halves the
    /// space the voices take.
    private func removeSources() {
        let files = FileManager.default.enumerator(at: Self.directory, includingPropertiesForKeys: nil)
        while let url = files?.nextObject() as? URL {
            guard url.pathExtension == "mlpackage" else { continue }
            try? FileManager.default.removeItem(at: url)
            files?.skipDescendants()
        }
    }

    /// Loads the model for `language` ahead of the first prompt.
    func warm(language: String) async {
        _ = try? await manager(for: language)
        scheduleUnload()
    }

    /// The prompt as WAV audio, rendered now or taken from an earlier `prepare`.
    func audio(_ text: String, voice: String, speed: Double) async -> Data? {
        let key = Key(text: text, voice: voice, speed: speed)
        let task = rendered[key] ?? render(key)
        let audio = await task.value
        if audio == nil { forget(key) }
        return audio
    }

    /// Renders the prompt in the background so it plays at once when it is due.
    func prepare(_ text: String, voice: String, speed: Double) {
        let key = Key(text: text, voice: voice, speed: speed)
        if rendered[key] == nil { _ = render(key) }
    }

    private func render(_ key: Key) -> Task<Data?, Never> {
        let language = Self.catalog.first { $0.id == key.voice }?.language ?? "en-US"
        let task = Task<Data?, Never> {
            guard let manager = try? await self.manager(for: language) else { return nil }
            guard let result = try? await manager.synthesizeDetailed(text: key.text, voice: key.voice, speed: Float(key.speed))
            else { return nil }
            return PromptAudio.wav(PromptAudio.normalized(result.samples), sampleRate: result.sampleRate)
        }
        rendered[key] = task
        order.append(key)
        if order.count > Self.cacheLimit { forget(order[0]) }
        scheduleUnload()
        return task
    }

    private func forget(_ key: Key) {
        rendered[key] = nil
        order.removeAll { $0 == key }
    }

    private func manager(for language: String) async throws -> KokoroAneManager {
        let variant = Self.variant(language)
        if let manager = managers[variant] { return manager }
        if let pending = loading[variant] { return try await pending.value }
        pruneOnce()
        let task = Task {
            let manager = Self.manager(variant)
            try await manager.initialize()
            return manager
        }
        loading[variant] = task
        defer { loading[variant] = nil }
        let manager = try await task.value
        for (other, loaded) in managers where other != variant { await loaded.cleanup() }
        managers = [variant: manager]
        return manager
    }

    /// The model holds a few hundred megabytes, so it leaves memory once guidance has been quiet for a while.
    private func scheduleUnload() {
        idle?.cancel()
        idle = Task {
            try? await Task.sleep(for: Self.unloadAfter)
            guard !Task.isCancelled else { return }
            await self.unload()
        }
    }

    func unload() async {
        for manager in managers.values { await manager.cleanup() }
        managers = [:]
        rendered = [:]
        order = []
    }

    private nonisolated static func variant(_ language: String) -> KokoroAneVariant {
        language.lowercased().hasPrefix("es") ? .spanish : .english
    }

    /// The GPU-free route without the folded generator: about 150 MB instead of 425, and fast enough for prompts.
    private nonisolated static func manager(_ variant: KokoroAneVariant) -> KokoroAneManager {
        KokoroAneManager(variant: variant, directory: directory, computeUnits: .aneTailCpu, version: .v3, foldedGenerator: false)
    }
}
