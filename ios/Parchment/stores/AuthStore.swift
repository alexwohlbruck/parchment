import Observation
import UIKit

@Observable
final class AuthStore {
    static let shared = AuthStore()

    /// The server the session belongs to. Each server keeps its own session.
    private(set) var server: URL
    private(set) var isSignedIn = false
    /// Nil while signed in means the profile hasn't loaded yet.
    private(set) var me: User?
    private(set) var picture: UIImage?

    @ObservationIgnored private let storage: SessionStorage
    @ObservationIgnored private let api: ApiClient
    @ObservationIgnored private let service: AuthService
    @ObservationIgnored private let defaults: UserDefaults

    init(
        server: URL = ServerStore.shared.selected,
        storage: SessionStorage = KeychainSessionStorage(),
        api: ApiClient = .shared,
        defaults: UserDefaults = .standard
    ) {
        self.server = server
        self.storage = storage
        self.api = api
        service = AuthService(api: api)
        self.defaults = defaults
        api.onUnauthorized = { [weak self] server in self?.unauthorized(by: server) }
        restore(for: server)

        #if DEBUG
        if !isSignedIn, let token = LaunchOptions.sessionToken {
            api.setSessionToken(token, for: server)
            isSignedIn = true
            me = cachedUser
        }
        #endif
    }

    func restore(for server: URL) {
        self.server = server
        let token = storage.token(for: server)
        api.setSessionToken(token, for: server)
        isSignedIn = token != nil
        me = token == nil ? nil : cachedUser
        picture = nil
        if let me { loadPicture(of: me) }
    }

    /// Only the server's verdict ends a session, so an offline launch keeps you signed in.
    func refresh() async {
        guard isSignedIn else { return }
        do {
            guard let user = try await service.currentUser() else { return end() }
            setUser(user)
        } catch {
            // A 401 already ended the session through `unauthorized(by:)`.
        }
    }

    func requestCode(for email: String) async throws {
        try await service.verifyEmail(email)
    }

    func signIn(email: String, code: String) async throws {
        begin(try await service.signIn(email: email, code: code))
    }

    func signInWithPasskey(using authorization: PasskeyAuthorization, autoFill: Bool = false) async throws {
        begin(try await service.signInWithPasskey(using: authorization, autoFill: autoFill))
    }

    func signOut() async {
        try? await service.signOut()
        end()
    }

    private func begin(_ session: SignedIn) {
        storage.setToken(session.token, for: server)
        api.setSessionToken(session.token, for: server)
        isSignedIn = true
        setUser(session.user)
    }

    private func end() {
        storage.setToken(nil, for: server)
        api.setSessionToken(nil, for: server)
        cachedUser = nil
        me = nil
        picture = nil
        isSignedIn = false
    }

    private func unauthorized(by server: URL) {
        guard server == self.server, isSignedIn else { return }
        end()
    }

    private func setUser(_ user: User) {
        let pictureChanged = user.picture != me?.picture
        me = user
        cachedUser = user
        if pictureChanged { loadPicture(of: user) }
    }

    private func loadPicture(of user: User) {
        guard let url = user.pictureURL else { return picture = nil }
        Task {
            let image = try? await service.picture(from: url)
            if me?.pictureURL == url { picture = image }
        }
    }

    private var cachedUserKey: String { "parchment-user:\(server.absoluteString)" }

    private var cachedUser: User? {
        get { defaults.data(forKey: cachedUserKey).flatMap { try? JSONDecoder().decode(User.self, from: $0) } }
        set { defaults.set(newValue.flatMap { try? JSONEncoder().encode($0) }, forKey: cachedUserKey) }
    }
}
