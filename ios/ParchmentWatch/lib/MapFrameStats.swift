#if DEBUG
import CoreGraphics
import Foundation
import os

/// `-watch-frame-stats YES`: logs the map's draw times and frame intervals while it moves, for 31i's frame targets.
enum MapFrameStats {
    static let enabled = UserDefaults.standard.bool(forKey: "watch-frame-stats")
    /// `-watch-map-autopan YES`: 10 s of flings in alternating directions, so frame stats come from the render loop
    /// rather than from injected touches.
    static let autopan = UserDefaults.standard.bool(forKey: "watch-map-autopan")

    static func runAutopan(_ model: MapCameraModel) async {
        try? await Task.sleep(for: .seconds(3))
        let velocities = [CGSize(width: -700, height: -250), CGSize(width: 700, height: 250), CGSize(width: -300, height: 650), CGSize(width: 300, height: -650)]
        for step in 0..<10 {
            model.dragChanged(.zero)
            model.dragEnded(velocities[step % velocities.count], reduceMotion: false)
            try? await Task.sleep(for: .seconds(1))
        }
    }
    private static let log = Logger(subsystem: "app.parchment.watch", category: "map-frames")
    /// A frame later than this missed a 60 Hz deadline.
    private static let janky = 1.5 / 60
    private static var draws: [Double] = []
    private static var intervals: [Double] = []
    private static var last: CFAbsoluteTime?

    static func record(drawSeconds: Double) {
        let now = CFAbsoluteTimeGetCurrent()
        draws.append(drawSeconds)
        if let last, now - last < 0.25 { intervals.append(now - last) }
        last = now
        if draws.count >= 300 { flush() }
    }

    static func note(_ text: String) {
        log.notice("\(text, privacy: .public)")
    }

    static func flush() {
        guard !draws.isEmpty else { return }
        let jank = intervals.isEmpty ? 0 : Double(intervals.filter { $0 > janky }.count) / Double(intervals.count) * 100
        let line = "frames \(draws.count) draw p50 \(ms(draws, 0.5)) p95 \(ms(draws, 0.95)) max \(ms(draws, 1)) "
            + "interval p50 \(ms(intervals, 0.5)) p95 \(ms(intervals, 0.95)) janky \(String(format: "%.1f", jank))%"
        log.notice("\(line, privacy: .public)")
        draws = []
        intervals = []
    }

    private static func ms(_ values: [Double], _ quantile: Double) -> String {
        guard !values.isEmpty else { return "-" }
        let sorted = values.sorted()
        return String(format: "%.2fms", sorted[min(Int(Double(sorted.count - 1) * quantile), sorted.count - 1)] * 1000)
    }
}
#endif
