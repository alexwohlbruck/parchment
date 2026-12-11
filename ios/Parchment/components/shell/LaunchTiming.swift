#if DEBUG
import Darwin
import Foundation
import OSLog

/// Logs launch milestones in milliseconds since the process started, for cold-start measurements.
@MainActor
enum LaunchTiming {
    private static let log = Logger(subsystem: "app.parchment", category: "ParchmentLaunch")
    private static var logged: Set<String> = []

    static func mark(_ milestone: String) {
        guard logged.insert(milestone).inserted else { return }
        let ms = Int((Date().timeIntervalSince1970 - processStart) * 1000)
        log.notice("\(milestone, privacy: .public) +\(ms)ms")
    }

    private static let processStart: TimeInterval = {
        var info = kinfo_proc()
        var size = MemoryLayout<kinfo_proc>.stride
        var mib: [Int32] = [CTL_KERN, KERN_PROC, KERN_PROC_PID, getpid()]
        guard sysctl(&mib, 4, &info, &size, nil, 0) == 0 else { return Date().timeIntervalSince1970 }
        let start = info.kp_proc.p_starttime
        return TimeInterval(start.tv_sec) + TimeInterval(start.tv_usec) / 1_000_000
    }()
}
#endif
