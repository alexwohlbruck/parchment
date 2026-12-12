import Foundation
import Observation
import ParchmentKit
import UIKit

/// The phone's maps and friends' pictures (31b, 31c, 31f): the last 20, by key, kept in the App Group.
@Observable
final class ImageStore {
    static let shared = ImageStore()

    static let capacity = 20
    private static let folder = "watch-images"

    /// Bumped per key when its image changes, so a view showing it redraws.
    private(set) var revisions: [String: Int] = [:]
    @ObservationIgnored private var cache: [String: UIImage] = [:]

    private var directory: URL? {
        guard let url = AppGroup.container?.appending(path: Self.folder) else { return nil }
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    private func file(_ key: String) -> URL? {
        directory?.appending(path: key.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? key).appendingPathExtension("png")
    }

    func image(_ key: String) -> UIImage? {
        _ = revisions[key]
        if let image = cache[key] { return image }
        guard let url = file(key), let image = UIImage(contentsOfFile: url.path()) else { return nil }
        cache[key] = image
        return image
    }

    func has(_ key: String) -> Bool {
        file(key).map { FileManager.default.fileExists(atPath: $0.path()) } ?? false
    }

    /// Takes a file the phone sent, evicting the least recently received beyond the capacity.
    func receive(_ source: URL, key: String) {
        guard let url = file(key) else { return }
        try? FileManager.default.removeItem(at: url)
        guard (try? FileManager.default.copyItem(at: source, to: url)) != nil else { return }
        try? (url as NSURL).setResourceValue(Date.now, forKey: .contentModificationDateKey)
        cache[key] = nil
        revisions[key, default: 0] += 1
        evict()
    }

    private func evict() {
        guard let directory, let files = try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: [.contentModificationDateKey]),
              files.count > Self.capacity else { return }
        let dated = files.map { ($0, (try? $0.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast) }
        for (url, _) in dated.sorted(by: { $0.1 < $1.1 }).prefix(files.count - Self.capacity) {
            try? FileManager.default.removeItem(at: url)
        }
        cache = [:]
    }

    func wipe() {
        if let directory { try? FileManager.default.removeItem(at: directory) }
        cache = [:]
        revisions = [:]
    }
}
