#if DEBUG
import Foundation

/// `battery-report.ts`: a battery run as text to paste into the ticket.
nonisolated enum BatteryReport {
    struct Reading: Equatable {
        /// Seconds since the run began.
        var t: TimeInterval
        /// 0–1; nil where the platform won't say.
        var level: Double?
        var charging: Bool?
        var hidden: Bool
        var navigating: Bool
        /// The guidance fix interval, where the platform paces fixes by time.
        var fixInterval: TimeInterval?
    }

    struct Meta {
        var saver: String
        var device: String
    }

    static let runDuration: TimeInterval = 20 * 60
    private static let reference: TimeInterval = 20 * 60

    /// `formatStopwatch`.
    static func stopwatch(_ seconds: TimeInterval) -> String {
        guard seconds.isFinite, seconds >= 0 else { return "0:00" }
        let whole = Int(seconds)
        return "\(whole / 60):" + String(format: "%02d", whole % 60)
    }

    /// The drain over the run, scaled to the ticket's 20 minute reference.
    static func drainPer20Min(start: Double, end: Double, elapsed: TimeInterval) -> Double? {
        elapsed > 0 ? (start - end) * reference / elapsed : nil
    }

    static func report(_ readings: [Reading], meta: Meta) -> String {
        let elapsed = readings.last?.t ?? 0
        let levels = readings.compactMap(\.level)
        var lines = ["Parchment battery run · \(stopwatch(elapsed)) · saver \(meta.saver)"]
        if let first = levels.first, let last = levels.last {
            let (start, end) = (first * 100, last * 100)
            let scaled = drainPer20Min(start: start, end: end, elapsed: elapsed).map { " · \(fixed($0))% per 20 min" } ?? ""
            lines.append("Battery \(String(format: "%.0f", start))% → \(String(format: "%.0f", end))% (−\(fixed(start - end))%)\(scaled)")
        } else {
            lines.append("Battery level unavailable")
        }
        if readings.contains(where: { $0.charging == true }) { lines.append("Warning: charging during the run") }
        if !readings.isEmpty {
            let n = Double(readings.count)
            let navigating = Double(readings.filter(\.navigating).count) / n
            let hidden = Double(readings.filter(\.hidden).count) / n
            lines.append("Navigating \(percent(navigating)) · screen hidden \(percent(hidden))")
            let counts = Dictionary(grouping: readings.filter(\.navigating).compactMap(\.fixInterval), by: { $0 }).mapValues(\.count)
            let intervals = counts.keys.sorted().map { "\(seconds($0)) s \(percent(Double(counts[$0]!) / n))" }
            if !intervals.isEmpty { lines.append("Fix interval \(intervals.joined(separator: ", "))") }
        }
        lines.append("Samples \(readings.count) · \(meta.device)")
        return lines.joined(separator: "\n")
    }

    private static func percent(_ fraction: Double) -> String { "\(Int((fraction * 100).rounded()))%" }
    private static func fixed(_ value: Double) -> String { String(format: "%.1f", value) }
    private static func seconds(_ value: TimeInterval) -> String {
        value == value.rounded() ? String(Int(value)) : String(value)
    }
}
#endif
