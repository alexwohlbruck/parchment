import ApplicationServices
import Foundation

/// A live window drag, simulated by writing the map window's size through the Accessibility API at 60 Hz: each write
/// returns once the app's main thread has taken the new size, so its time is the app's cost of one resize step.
struct ResizeRun {
    struct Report {
        var steps: [Double]
        var frames: [Double]
        var seconds: Double

        /// A frame interval over twice the display's: at least one frame dropped.
        var hitchesPerSecond: Double { Double(frames.filter { $0 > 2 * ResizeRun.frameInterval * 1000 }.count) / seconds }

        var description: String {
            func p(_ values: [Double], _ q: Double) -> String {
                guard !values.isEmpty else { return "—" }
                let sorted = values.sorted()
                return String(format: "%.1f", sorted[min(sorted.count - 1, Int(Double(sorted.count) * q))])
            }
            return """
            resize steps \(steps.count) over \(String(format: "%.2f", seconds)) s
              step (main thread) p50 \(p(steps, 0.5)) ms  p95 \(p(steps, 0.95)) ms  max \(p(steps, 1))
              frame interval     p50 \(p(frames, 0.5)) ms  p95 \(p(frames, 0.95)) ms  (\(frames.count + 1) frames)
              hitches            \(String(format: "%.1f", hitchesPerSecond)) / s
            """
        }
    }

    static let frameInterval = 1.0 / 60

    let app: App
    var steps = 240
    var stride: CGFloat = 6

    /// Sweeps the width down and back up, as a drag of the window's edge does, then restores the starting size.
    func run() -> Report? {
        guard let window = app.mapWindow else { return nil }
        let start = window.frame.size
        let frames = FrameWatch.start(pid: app.pid)
        frames?.arm()
        var stepTimes: [Double] = []
        let began = Date()
        for index in 0..<steps {
            let phase = index % 120
            let offset = CGFloat(phase < 60 ? phase : 120 - phase) * stride
            var size = CGSize(width: start.width - offset, height: start.height - offset / 2)
            let tick = Date()
            guard let value = AXValueCreate(.cgSize, &size) else { continue }
            window.set(kAXSizeAttribute, value)
            let took = Date().timeIntervalSince(tick)
            stepTimes.append(took * 1000)
            let next = began.addingTimeInterval(Double(index + 1) * Self.frameInterval)
            let wait = next.timeIntervalSinceNow
            if wait > 0 { usleep(useconds_t(wait * 1_000_000)) }
        }
        let seconds = Date().timeIntervalSince(began)
        usleep(100_000)
        let ended = began.addingTimeInterval(seconds)
        let times = (frames?.timeline.map(\.0) ?? []).filter { $0 <= ended }
        frames?.stop()
        var restore = start
        if let value = AXValueCreate(.cgSize, &restore) { window.set(kAXSizeAttribute, value) }
        let intervals = zip(times.dropFirst(), times).map { $0.timeIntervalSince($1) * 1000 }
        return Report(steps: stepTimes, frames: intervals, seconds: seconds)
    }
}
