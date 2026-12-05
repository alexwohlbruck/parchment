/// What `POST auth/sessions` and passkey verification return. `token` is the session id.
nonisolated struct SignedIn: Decodable, Sendable {
    let token: String
    let user: User
}

/// `GET auth/sessions/current`, which answers 204 when signed out.
nonisolated struct CurrentSession: Decodable, Sendable {
    let user: User
}
