#if DEBUG
import Foundation
import ParchmentKit

/// Debug builds: each ride's trace as `Documents/ride-traces/ride-{epoch ms}.jsonl`, the latest 10 kept, to replay in
/// `RideReplayTests`. Copy them off with Xcode's Download Container, or `simctl get_app_container` on a simulator.
enum RideTraceFiles {
    private static let kept = 10

    static func open() -> RideTraceRecorder? {
        let fm = FileManager.default
        guard let documents = fm.urls(for: .documentDirectory, in: .userDomainMask).first else { return nil }
        let dir = documents.appendingPathComponent("ride-traces", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        let old = (try? fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []
        for file in old.sorted(by: { $0.lastPathComponent > $1.lastPathComponent }).dropFirst(kept - 1) { try? fm.removeItem(at: file) }
        let url = dir.appendingPathComponent("ride-\(Int(Date().timeIntervalSince1970 * 1000)).jsonl")
        guard fm.createFile(atPath: url.path, contents: nil), let handle = try? FileHandle(forWritingTo: url) else { return nil }
        return RideTraceRecorder(write: { line in try? handle.write(contentsOf: Data((line + "\n").utf8)) }, finish: { try? handle.close() })
    }
}
#endif
