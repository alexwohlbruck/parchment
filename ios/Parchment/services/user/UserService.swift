import Foundation
import ParchmentKit

/// The server's `users/me` profile endpoints, as the web's `user.service.ts`.
struct UserService {
    var api: ApiClient = .shared

    /// Each name trimmed, or null when empty, so clearing one removes it.
    func updateProfile(firstName: String, lastName: String) async throws {
        try await api.patch("users/me/profile", body: ProfileUpdate(firstName: firstName, lastName: lastName))
    }

    /// Returns the new picture's URL.
    func uploadAvatar(jpeg: Data) async throws -> String {
        let response: AvatarResponse = try await api.upload("users/me/avatar", file: jpeg, field: "file",
                                                            filename: "avatar.jpg", mimeType: "image/jpeg")
        return response.picture
    }

    func deleteAvatar() async throws {
        try await api.delete("users/me/avatar")
    }
}

nonisolated struct ProfileUpdate: Encodable, Equatable, Sendable {
    let firstName: String?
    let lastName: String?

    init(firstName: String, lastName: String) {
        self.firstName = Self.trimmedOrNil(firstName)
        self.lastName = Self.trimmedOrNil(lastName)
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(firstName, forKey: .firstName)
        try container.encode(lastName, forKey: .lastName)
    }

    private static func trimmedOrNil(_ name: String) -> String? {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    private enum CodingKeys: String, CodingKey { case firstName, lastName }
}

private struct AvatarResponse: Decodable {
    let picture: String
}
