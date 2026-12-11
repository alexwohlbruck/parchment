import Foundation
import ParchmentKit

/// The web's `services/library/import.service.ts`: the server's `library/import` routes.
struct LibraryImportService {
    /// How many places the server resolves per request.
    static let resolveBatch = 25
    /// How many notes one request may leave.
    static let noteBatch = 20

    enum NoteOutcome: String, CaseIterable, Sendable {
        case noted, mapped, alreadyNoted = "already-noted", noAccount = "no-account", failed
    }

    var api: ApiClient = .shared

    func resolve(_ places: [ImportEntry], near: Coordinates?) async throws -> [ResolvedCandidate] {
        var body: [String: JSONValue] = ["places": .array(places.map(\.candidate))]
        if let near { body["near"] = ["lat": .number(near.lat), "lng": .number(near.lng)] }
        let answers: [JSONValue] = try await api.post("library/import/resolve", body: JSONValue.object(body))
        return answers.compactMap(ResolvedCandidate.init(json:))
    }

    func appleGuide(_ url: String) async throws -> (name: String?, places: [ResolvedCandidate]) {
        let guide: JSONValue = try await api.post("library/import/apple-guide", body: JSONValue.object(["url": .string(url)]), timeout: 180)
        return (guide["name"]?.stringValue, (guide["places"]?.arrayValue ?? []).compactMap(ResolvedCandidate.init(json:)))
    }

    func leaveNotes(_ places: [(name: String, lat: Double, lng: Double)]) async throws -> [NoteOutcome] {
        let body: JSONValue = ["places": .array(places.map { ["name": .string($0.name), "lat": .number($0.lat), "lng": .number($0.lng)] })]
        let response: JSONValue = try await api.post("library/import/notes", body: body, timeout: 120)
        return (response["outcomes"]?.arrayValue ?? []).map { $0.stringValue.flatMap(NoteOutcome.init) ?? .failed }
    }
}
