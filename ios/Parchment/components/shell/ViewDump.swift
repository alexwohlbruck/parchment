#if DEBUG
import UIKit

/// `-dump-views YES`: every window's views on stderr after 10 s, one per line with its frame in window coordinates,
/// to find what draws where.
enum ViewDump {
    static func scheduleIfRequested() {
        guard UserDefaults.standard.bool(forKey: "dump-views") else { return }
        Task {
            try? await Task.sleep(for: .seconds(10))
            for scene in UIApplication.shared.connectedScenes {
                let windows = (scene as? UIWindowScene)?.windows.map { "\(type(of: $0)) \($0.bounds.size) root=\($0.rootViewController.map { String(describing: type(of: $0)).prefix(80) } ?? "-")" } ?? []
                FileHandle.standardError.write(Data("VIEWDUMP scene \(type(of: scene)) role=\(scene.session.role.rawValue) delegate=\(scene.delegate.map { "\(type(of: $0))" } ?? "-") windows=\(windows)\n".utf8))
            }
            let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
            for window in windows {
                var out = "VIEWDUMP window \(type(of: window)) level=\(window.windowLevel.rawValue)\n"
                walk(window, in: window, depth: 0, into: &out)
                FileHandle.standardError.write(Data(out.utf8))
            }
        }
    }

    private static func walk(_ view: UIView, in window: UIWindow, depth: Int, into out: inout String) {
        let frame = view.convert(view.bounds, to: window).integral
        let name = String(describing: type(of: view)).prefix(90)
        let layer = String(describing: type(of: view.layer))
        out += "VD \(depth) \(name) layer=\(layer) x=\(Int(frame.minX)) y=\(Int(frame.minY)) w=\(Int(frame.width)) h=\(Int(frame.height))"
            + " alpha=\(view.alpha) hidden=\(view.isHidden) bg=\(view.backgroundColor.map { "\($0)" } ?? "-")\n"
        for sub in view.layer.sublayers ?? [] where !(sub.delegate is UIView) { walk(sub, in: window, depth: depth + 1, into: &out) }
        for sub in view.subviews { walk(sub, in: window, depth: depth + 1, into: &out) }
    }

    private static func walk(_ layer: CALayer, in window: UIWindow, depth: Int, into out: inout String) {
        let frame = layer.convert(layer.bounds, to: window.layer).integral
        out += "VL \(depth) \(type(of: layer)) name=\(layer.name ?? "-") x=\(Int(frame.minX)) y=\(Int(frame.minY)) w=\(Int(frame.width)) h=\(Int(frame.height))"
            + " opacity=\(layer.opacity) hidden=\(layer.isHidden) contents=\(layer.contents != nil) radius=\(layer.cornerRadius)\n"
        for sub in layer.sublayers ?? [] { walk(sub, in: window, depth: depth + 1, into: &out) }
    }
}
#endif
