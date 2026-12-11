/// `stop-spine.ts`: placing a point on the line page's column of stops.
nonisolated enum StopSpine {
    /// Where a distance along the route falls between the two stops it lies between, given each stop's centre and
    /// distance along; off the drawn path it pins to the nearer end. The stops may run either way.
    static func interpolate(centers: [Double], along: [Double], distance: Double) -> Double {
        guard let lowest = along.min(), let highest = along.max(), let lastCenter = centers.last else { return 0 }
        let d = min(max(distance, lowest), highest)
        for i in 0..<max(along.count - 1, 0) {
            let lo = min(along[i], along[i + 1]), hi = max(along[i], along[i + 1])
            guard d >= lo, d <= hi else { continue }
            let t = hi == lo ? 0 : (d - lo) / (hi - lo)
            return centers[i] + (centers[i + 1] - centers[i]) * (along[i] <= along[i + 1] ? t : 1 - t)
        }
        return lastCenter
    }

    /// `timetablePosition`: where a run is by its timetable, between the last call it has made and the next. `times`
    /// holds each stop's call in seconds, nil where the run has none. Nil once the run has finished or has no times.
    static func timetablePosition(centers: [Double], times: [Double?], now: Double) -> Double? {
        let timed = times.enumerated().compactMap { index, time in time.map { (index, $0) } }
        guard let lastTimed = timed.last, now < lastTimed.1 else { return nil }
        guard let next = timed.firstIndex(where: { $0.1 > now }), next > 0 else { return centers[timed[0].0] }
        let a = timed[next - 1], b = timed[next]
        let t = (now - a.1) / (b.1 - a.1)
        return centers[a.0] + (centers[b.0] - centers[a.0]) * t
    }
}
