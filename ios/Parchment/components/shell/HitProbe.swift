#if DEBUG
import notify
import UIKit

/// `-hit-probe YES`: answers the Darwin notification `app.parchment.hit-probe` with what a click at a window point would
/// reach, on stderr. The point is its state, `x << 32 | y` in window points. `scripts/mac-e2e` drives it, so hit areas
/// are checked without moving the pointer.
enum HitProbe {
    private static var token: Int32 = NOTIFY_TOKEN_INVALID

    static func startIfRequested() {
        guard UserDefaults.standard.bool(forKey: "hit-probe"), token == NOTIFY_TOKEN_INVALID else { return }
        notify_register_dispatch("app.parchment.hit-probe", &token, .main) { token in
            var state: UInt64 = 0
            notify_get_state(token, &state)
            MainActor.assumeIsolated { probe(CGPoint(x: CGFloat(state >> 32), y: CGFloat(state & 0xFFFF_FFFF))) }
        }
    }

    private static func probe(_ point: CGPoint) {
        let window = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
            .first { !$0.isHidden && $0.bounds.contains(point) && $0.windowLevel == .normal }
        var chain: [String] = []
        var view = window?.hitTest(point, with: nil)
        while let current = view, chain.count < 8 {
            chain.append(String(describing: type(of: current)).prefix(60).description)
            view = current.superview
        }
        FileHandle.standardError.write(Data("HITPROBE \(Int(point.x)),\(Int(point.y)) \(chain.joined(separator: " < "))\n".utf8))
    }
}
#endif
