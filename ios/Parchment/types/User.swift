import Foundation

/// The session user, `sessionUserSchema` on the server.
nonisolated struct User: Codable, Equatable, Sendable {
    let id: String
    let email: String
    let firstName: String?
    let lastName: String?
    let alias: String?
    let picture: String?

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
