import Foundation
import ParchmentKit

/// `street-imagery.service.ts`: the nearest Mapillary image to a point, from our server. Answers are kept for the
/// session per server, since the endpoint allows only 20 a minute signed out.
final class StreetImageryService {
    static let shared = StreetImageryService()

    private struct Answer: Decodable { var preview: StreetImageryPreview? }

    private let api: ApiClient
    private var answers = LRUMap<String, StreetImageryPreview?>(capacity: 50)

    init(api: ApiClient = .shared) {
        self.api = api
    }

    /// Nil for no image within 50 m, or any failure: the callers hide quietly.
    func preview(at point: Coordinates) async -> StreetImageryPreview? {
        let key = "\(api.baseURL.absoluteString)|\(StreetViewRules.previewKey(point))"
        if let cached = answers.get(key) { return cached }
        guard let answer: Answer = try? await api.get("places/street-imagery", query: ["lat": "\(point.lat)", "lng": "\(point.lng)"]) else {
            return nil
        }
        guard !Task.isCancelled else { return nil }
        answers.set(key, answer.preview)
        return answer.preview
    }
}
