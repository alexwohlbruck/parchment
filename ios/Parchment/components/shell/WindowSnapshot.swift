#if DEBUG
import UIKit

/// `-window-snapshot name.png`: each window drawn into the temporary directory, for screenshots without the screen.
enum WindowSnapshot {
    static func scheduleIfRequested() {
        guard let name = LaunchOptions.windowSnapshot else { return }
        Task {
            try? await Task.sleep(for: .seconds(8))
            let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
                .filter { !$0.isHidden && $0.bounds.width > 0 }
            for (index, window) in windows.enumerated() {
                let image = UIGraphicsImageRenderer(bounds: window.bounds).image { _ in
                    window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
                }
                let url = FileManager.default.temporaryDirectory.appending(path: index == 0 ? name : "\(index)-\(name)")
                try? image.pngData()?.write(to: url)
                print("window-snapshot: \(url.path)")
            }
        }
    }
}
#endif
