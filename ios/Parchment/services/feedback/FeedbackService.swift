import Foundation
import ParchmentKit

/// The server's feedback board (`feedback.service.ts`).
struct FeedbackService {
    nonisolated struct Board: Decodable, Identifiable, Equatable, Sendable {
        let id: String
        let name: String
        let description: String?
    }

    nonisolated struct Boards: Decodable, Sendable {
        let boards: [Board]
        let portalLoginEnabled: Bool
    }

    var api: ApiClient = .shared

    func boards() async throws -> Boards {
        try await api.get("feedback/boards")
    }

    /// The submitted post's page, when the board gives one.
    func submit(boardId: String, title: String, content: String, screenshots: [FeedbackScreenshot]) async throws -> URL? {
        struct Response: Decodable { let url: String? }
        let response: Response = try await api.upload("feedback", fields: [("boardId", boardId), ("title", title), ("content", content)],
                                                      files: screenshots.enumerated().map { i, shot in
                                                          MultipartFile(field: "screenshots", filename: "screenshot-\(i + 1).\(shot.fileExtension)",
                                                                        mimeType: shot.mimeType, data: shot.data)
                                                      })
        return response.url.flatMap(URL.init(string:))
    }

    /// A signed-in link to the board, or to one post on it.
    func portalLogin(postUrl: URL? = nil) async throws -> URL {
        struct Body: Encodable { let postUrl: String? }
        struct Response: Decodable { let url: String }
        let response: Response = try await api.post("feedback/portal-login", body: Body(postUrl: postUrl?.absoluteString))
        guard let url = URL(string: response.url) else { throw URLError(.badURL) }
        return url
    }
}

/// An image to attach, checked as `FeedbackScreenshots.vue` checks them.
nonisolated struct FeedbackScreenshot: Identifiable, Equatable, Sendable {
    static let limit = 4
    static let maxBytes = 10 * 1024 * 1024
    static let types = ["image/png": "png", "image/jpeg": "jpg", "image/webp": "webp"]

    enum Problem: Equatable { case type, tooLarge, limit }

    let id = UUID()
    let data: Data
    let mimeType: String

    var fileExtension: String { Self.types[mimeType] ?? "jpg" }

    /// Adds what fits; the problems name what was left out.
    static func add(_ candidates: [FeedbackScreenshot], to current: [FeedbackScreenshot]) -> (all: [FeedbackScreenshot], problems: [Problem]) {
        var problems: [Problem] = []
        let images = candidates.filter { types[$0.mimeType] != nil }
        if images.count < candidates.count { problems.append(.type) }
        let fitting = images.filter { $0.data.count <= maxBytes }
        if fitting.count < images.count { problems.append(.tooLarge) }
        let room = max(0, limit - current.count)
        if fitting.count > room { problems.append(.limit) }
        return (current + fitting.prefix(room), problems)
    }

    static func canSubmit(boardId: String?, title: String) -> Bool {
        boardId != nil && !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}
