import Foundation
import ParchmentKit

/// `moderation.service.ts`.
nonisolated struct UserBlock: Codable, Identifiable, Equatable, Sendable {
    var id: String
    var authorKey: String
    var label: String
    var createdAt: String
}

/// A report as a moderator reads it (`ContentReport`).
nonisolated struct ContentReport: Decodable, Identifiable, Equatable, Sendable {
    struct Context: Decodable, Equatable, Sendable { var text: String?; var authorName: String?; var placeName: String? }

    var id: String
    var reporterEmail: String?
    var contentType: String
    var authorKey: String?
    var reason: String
    var details: String?
    var context: Context
    var status: String
    var createdAt: String

    var typeKey: String { "settings.reports.types.\(contentType == "ask-answer" ? "askAnswer" : contentType)" }
    var reasonKey: String { "moderation.reasons.\(reason == "false-info" ? "falseInfo" : reason)" }
}

struct ModerationService {
    var api: ApiClient = .shared

    func report(_ target: ReportTarget, reason: ReportReason, details: String) async throws {
        struct Body: Encodable {
            var contentType: ReportTarget.ContentType
            var contentId: String
            var authorKey: String?
            var reason: ReportReason
            var details: String?
            var context: ReportTarget.Context
        }
        let trimmed = details.trimmingCharacters(in: .whitespacesAndNewlines)
        try await api.post("moderation/reports", body: Body(contentType: target.contentType, contentId: target.contentId,
                                                           authorKey: target.authorKey, reason: reason,
                                                           details: trimmed.isEmpty ? nil : trimmed, context: target.context))
    }

    /// The caller's blocks, and what they reported as content keys.
    func blocks() async throws -> (blocks: [UserBlock], reported: [String]) {
        struct Response: Decodable { var blocks: [UserBlock]; var reported: [String]? }
        let response: Response = try await api.get("moderation/blocks")
        return (response.blocks, response.reported ?? [])
    }

    func block(authorKey: String, label: String) async throws -> UserBlock {
        struct Response: Decodable { var block: UserBlock }
        let response: Response = try await api.post("moderation/blocks", body: ["authorKey": authorKey, "label": label])
        return response.block
    }

    func unblock(id: String) async throws {
        try await api.delete("moderation/blocks/\(id)")
    }

    func reports(status: String) async throws -> [ContentReport] {
        struct Page: Decodable { var data: [ContentReport] }
        let page: Page = try await api.get("moderation/reports", query: ["status": status])
        return page.data
    }

    func setStatus(_ id: String, _ status: String) async throws {
        try await api.patch("moderation/reports/\(id)", body: ["status": status])
    }
}
