#if DEBUG
import Foundation
import MapLibre
import os

/// The engine's frames over each second, logged under `ParchmentFrames` (`-frame-stats on`), as Android's
/// `FrameStatsWindow` does: frames, mean and worst CPU frame time, and mean draw calls.
final class FrameStatsLog {
    private let log = Logger(subsystem: "app.parchment", category: "ParchmentFrames")
    private var start = Date()
    private var frames = 0
    private var cpuTotal = 0.0
    private var cpuWorst = 0.0
    private var draws = 0

    func add(_ stats: MLNRenderingStats) {
        let cpu = (stats.encodingTime + stats.renderingTime) * 1000
        frames += 1
        cpuTotal += cpu
        cpuWorst = max(cpuWorst, cpu)
        draws += Int(stats.numDrawCalls)
        let elapsed = Date().timeIntervalSince(start)
        guard elapsed >= 1 else { return }
        let line = String(format: "frames=%d fps=%.1f cpu_ms=%.2f cpu_max_ms=%.2f draws=%.0f",
                          frames, Double(frames) / elapsed, cpuTotal / Double(frames), cpuWorst, Double(draws) / Double(frames))
        log.notice("\(line, privacy: .public)")
        start = Date()
        frames = 0
        cpuTotal = 0
        cpuWorst = 0
        draws = 0
    }
}
#endif
