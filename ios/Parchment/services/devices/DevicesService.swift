import Foundation
import ParchmentKit

/// `devices.service.ts` plus the device-side calls the web never makes: registering, reporting and push tokens.
struct DevicesService {
    var api: ApiClient = .shared

    nonisolated struct Registration: Encodable, Sendable {
        var deviceId: String
        var platform: DeviceWire.Platform
        var formFactor: DeviceWire.FormFactor
        var appVersion: String?
        var osVersion: String?
        var encryptedInfo: String?
    }

    nonisolated struct Registered: Decodable, Sendable {
        var device: DeviceWire
        var primaryDeviceId: String?
    }

    nonisolated struct Listing: Decodable, Sendable {
        struct Push: Decodable, Equatable, Sendable {
            var ios: Bool
            var android: Bool
        }

        var devices: [DeviceWire]
        var primaryDeviceId: String?
        var push: Push
    }

    nonisolated struct PushToken: Encodable, Sendable {
        enum Kind: String, Encodable, Sendable {
            case apnsLocation = "apns-location", apns
        }

        var kind: Kind
        var token: String
        var environment: String?
        var capabilities: [String]
    }

    /// `GET /location/e2ee/requests/:id`.
    nonisolated struct ResolvedRequest: Decodable, Equatable, Sendable {
        enum Kind: String, Decodable, Sendable { case friend, device }

        var kind: Kind
        var viewers: [String]
        var look: Bool
    }

    func register(_ registration: Registration, server: URL? = nil) async throws -> Registered {
        try await api.post("devices", body: registration, server: server)
    }

    func list() async throws -> Listing {
        try await api.get("devices")
    }

    func makePrimary() async throws {
        try await api.post("devices/current/primary")
    }

    func removeCurrent(server: URL? = nil) async throws {
        try await api.delete("devices/current", server: server)
    }

    func remove(_ id: String) async throws {
        try await api.delete("devices/\(id)")
    }

    func report(encryptedLocation: String, nonce: String, server: URL? = nil) async throws {
        struct Body: Encodable { var encryptedLocation: String; var nonce: String }
        try await api.post("devices/current/location", body: Body(encryptedLocation: encryptedLocation, nonce: nonce), server: server)
    }

    func locate(_ id: String) async throws -> RequestAnswer {
        try await api.post("devices/\(id)/locate")
    }

    func setPushToken(_ token: PushToken) async throws {
        try await api.put("devices/current/push-tokens", body: token)
    }

    func removePushToken(_ kind: PushToken.Kind) async throws {
        try await api.delete("devices/current/push-tokens/\(kind.rawValue)")
    }

    func resolveRequest(_ id: String, server: URL? = nil) async throws -> ResolvedRequest {
        try await api.get("location/e2ee/requests/\(id)", server: server)
    }
}
