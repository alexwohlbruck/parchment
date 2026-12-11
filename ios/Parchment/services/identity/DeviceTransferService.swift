import Foundation
import ParchmentKit

/// `device-transfer.service.ts`: the server holds a short-lived session between the two devices and never sees the seed.
struct DeviceTransferService {
    var api: ApiClient = .shared

    struct Session: Decodable { var sessionId: String }

    func start(receiverPub: String, server: URL) async throws -> String {
        let session: Session = try await api.post("device-transfer", body: ["receiverEphemeralPub": receiverPub], server: server)
        return session.sessionId
    }

    /// Nil until the sender has uploaded (425).
    func poll(_ sessionId: String, server: URL) async throws -> DeviceTransfer.Payload? {
        struct Row: Decodable { var senderEphemeralPub, sealedSeed, senderSignature: String? }
        do {
            let row: Row = try await api.get("device-transfer/\(sessionId)", server: server)
            guard let sender = row.senderEphemeralPub, let sealed = row.sealedSeed, let signature = row.senderSignature else { return nil }
            return DeviceTransfer.Payload(senderEphemeralPub: sender, sealedSeed: sealed, senderSignature: signature)
        } catch ApiError.status(425, _) {
            return nil
        }
    }

    func upload(_ payload: DeviceTransfer.Payload, sessionId: String, server: URL) async throws {
        try await api.post("device-transfer/\(sessionId)/upload", body: payload, server: server)
    }

    func cancel(_ sessionId: String, server: URL) {
        Task { _ = try? await api.delete("device-transfer/\(sessionId)", server: server) }
    }
}
