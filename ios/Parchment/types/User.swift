import Foundation

/// The session user, `sessionUserSchema` on the server.
nonisolated struct User: Codable, Equatable, Sendable {
    let id: String
    let email: String
    let firstName: String?
    let lastName: String?
    let alias: String?
    let picture: String?
    /// `.some(nil)`: the server says onboarding isn't done. Nil when the record predates the field, which never counts.
    let onboardingCompletedAt: String??

    init(id: String, email: String, firstName: String?, lastName: String?, alias: String?, picture: String?,
         onboardingCompletedAt: String?? = nil) {
        self.id = id
        self.email = email
        self.firstName = firstName
        self.lastName = lastName
        self.alias = alias
        self.picture = picture
        self.onboardingCompletedAt = onboardingCompletedAt
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        email = try container.decode(String.self, forKey: .email)
        firstName = try container.decodeIfPresent(String.self, forKey: .firstName)
        lastName = try container.decodeIfPresent(String.self, forKey: .lastName)
        alias = try container.decodeIfPresent(String.self, forKey: .alias)
        picture = try container.decodeIfPresent(String.self, forKey: .picture)
        onboardingCompletedAt = container.contains(.onboardingCompletedAt)
            ? .some(try container.decodeIfPresent(String.self, forKey: .onboardingCompletedAt))
            : nil
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(id, forKey: .id)
        try container.encode(email, forKey: .email)
        try container.encodeIfPresent(firstName, forKey: .firstName)
        try container.encodeIfPresent(lastName, forKey: .lastName)
        try container.encodeIfPresent(alias, forKey: .alias)
        try container.encodeIfPresent(picture, forKey: .picture)
        if let onboardingCompletedAt { try container.encode(onboardingCompletedAt, forKey: .onboardingCompletedAt) }
    }

    private enum CodingKeys: String, CodingKey { case id, email, firstName, lastName, alias, picture, onboardingCompletedAt }

    var needsOnboarding: Bool { onboardingCompletedAt == .some(nil) }

    func with(firstName: String?? = nil, lastName: String?? = nil, picture: String?? = nil,
              onboardingCompletedAt: String?? = nil) -> User {
        User(id: id, email: email, firstName: firstName ?? self.firstName, lastName: lastName ?? self.lastName, alias: alias,
             picture: picture ?? self.picture, onboardingCompletedAt: onboardingCompletedAt ?? self.onboardingCompletedAt)
    }

    var name: String {
        let full = [firstName, lastName].compactMap { $0 }.joined(separator: " ")
        return full.isEmpty ? (alias ?? email) : full
    }

    var initials: String {
        let letters = [firstName, lastName].compactMap { $0?.first }
        return letters.isEmpty ? String(email.prefix(1)).uppercased() : String(letters).uppercased()
    }

    var pictureURL: URL? {
        picture.flatMap(URL.init(string:))
    }
}
