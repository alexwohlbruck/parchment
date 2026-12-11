import Foundation
import ParchmentKit

/// The server's `users/me` profile endpoints, as the web's `user.service.ts`.
struct UserService {
    var api: ApiClient = .shared

    /// Each name trimmed, or null when empty, so clearing one removes it.
    func updateProfile(firstName: String, lastName: String) async throws {
        try await api.patch("users/me/profile", body: ProfileUpdate(firstName: firstName, lastName: lastName))
    }

    /// Onboarding's save: the names, and a generated picture when the user has none.
    func updateProfile(firstName: String, lastName: String, picture: String?) async throws {
        try await api.patch("users/me/profile", body: ProfileUpdate(firstName: firstName, lastName: lastName, picture: picture))
    }

    /// The server's completion time.
    func completeOnboarding() async throws -> String {
        struct Response: Decodable { let onboardingCompletedAt: String }
        let response: Response = try await api.post("users/me/onboarding/complete")
        return response.onboardingCompletedAt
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
    /// Left out when nil, so the photo stays as it is.
    let picture: String?

    init(firstName: String, lastName: String, picture: String? = nil) {
        self.firstName = Self.trimmedOrNil(firstName)
        self.lastName = Self.trimmedOrNil(lastName)
        self.picture = picture
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(firstName, forKey: .firstName)
        try container.encode(lastName, forKey: .lastName)
        try container.encodeIfPresent(picture, forKey: .picture)
    }

    private static func trimmedOrNil(_ name: String) -> String? {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    private enum CodingKeys: String, CodingKey { case firstName, lastName, picture }
}

private struct AvatarResponse: Decodable {
    let picture: String
}
