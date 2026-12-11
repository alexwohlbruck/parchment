import Foundation
import ParchmentKit

/// Bytes of one real tile per source, for the size estimate (`tile-sample.service.ts`): one GET per URL, remembered.
final class TileSampleService {
    static let shared = TileSampleService()
    private static let maxSamples = 500

    private var samples: [String: Double] = [:]
    private let session: URLSession

    init(session: URLSession = .shared) {
        self.session = session
    }

    func bytes(_ url: String) async -> Double? {
        if let known = samples[url] { return known }
        guard let target = URL(string: url) else { return nil }
        var request = URLRequest(url: target)
        request.setValue(AppInfo.userAgent, forHTTPHeaderField: "User-Agent")
        guard let (data, response) = try? await session.data(for: request) else { return nil }
        let ok = (response as? HTTPURLResponse).map { (200..<300).contains($0.statusCode) } ?? false
        if samples.count >= Self.maxSamples { samples = [:] }
        samples[url] = ok ? Double(data.count) : 0
        return samples[url]
    }
}
