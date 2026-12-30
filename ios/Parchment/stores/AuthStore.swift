import Observation
import ParchmentKit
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
    /// The session's permission ids, cached so admin pages don't flicker in on launch.
    private(set) var permissions: Set<String> = []

    /// Told when the server confirms the session's user, and with nil when the session ends or the server changes.
    @ObservationIgnored var onUser: ((User?) -> Void)?

    @ObservationIgnored private let storage: SessionStorage
    @ObservationIgnored private let api: ApiClient
    @ObservationIgnored private let service: AuthService
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let userCache: UserCacheService
    @ObservationIgnored var onPasskeySignIn: ((PrfAssertion) -> Void)?

    init(
        server: URL = ServerStore.shared.selected,
        storage: SessionStorage = SecureSessionStorage(),
        api: ApiClient = .shared,
        defaults: UserDefaults = .standard,
        scope: AccountScope = .shared,
        realtime: RealtimeService = .shared
    ) {
        self.server = server
        self.storage = storage
        self.api = api
        service = AuthService(api: api)
        self.defaults = defaults
        userCache = UserCacheService(api: api, storage: storage, scope: scope, realtime: realtime, defaults: defaults)
        api.onUnauthorized = { [weak self] server in self?.unauthorized(by: server) }
        restore(for: server)

        #if DEBUG
        if LaunchOptions.adminFixture {
            IntegrationDefinition.iconBase = AdminFixture.iconBase
            isSignedIn = true
            me = AdminFixture.me
            permissions = AdminFixture.allPermissions
            return
        }
        if !isSignedIn, let token = LaunchOptions.sessionToken {
            api.setSessionToken(token, for: server)
            isSignedIn = true
            me = cachedUser
            permissions = cachedPermissions
            if let me { loadPicture(of: me) }
        }
        if isSignedIn, me == nil, LaunchOptions.onboarding != nil {
            me = User(id: "preview", email: "magellan@parchment.app", firstName: nil, lastName: nil, alias: nil, picture: nil)
        }
        #endif
    }

    func restore(for server: URL) {
        if server != self.server { onUser?(nil) }
        self.server = server
        confirmedByServer = false
        let token = storage.token(for: server)
        api.setSessionToken(token, for: server)
        isSignedIn = token != nil
        me = token == nil ? nil : cachedUser
        permissions = token == nil ? [] : cachedPermissions
        picture = nil
        if let me { loadPicture(of: me) }
    }

    /// Only the server's verdict ends a session, so an offline launch keeps you signed in.
    func refresh() async {
        guard isSignedIn else { return }
        #if DEBUG
        if LaunchOptions.adminFixture { return }
        #endif
        let server = server
        do {
            guard let user = try await service.currentUser() else { return end() }
            guard server == self.server, isSignedIn else { return }
            setUser(user)
            confirmedByServer = true
            onUser?(user)
            setPermissions(try await service.permissions())
        } catch {
            // A 401 already ended the session through `unauthorized(by:)`.
        }
    }

    func hasPermission(_ rule: PermissionRule) -> Bool {
        rule.allows(permissions)
    }

    func requestCode(for email: String) async throws {
        try await service.verifyEmail(email)
    }

    func signIn(email: String, code: String) async throws {
        begin(try await service.signIn(email: email, code: code))
    }

    /// The assertion goes on to unlock the identity (`autoUnlockAfterSignIn`), in the same tap when it
    /// carried a PRF output.
    func signInWithPasskey(using authorization: PasskeyAuthorization, autoFill: Bool = false) async throws {
        let (session, assertion) = try await service.signInWithPasskey(using: authorization, autoFill: autoFill)
        begin(session)
        onPasskeySignIn?(assertion)
    }

    func signOut() async {
        let server = server
        await DevicesStore.shared.signOut(server: server)
        await MangroveStore.shared.signOut()
        await userCache.signOut(server: server, userId: me?.id)
        if server == self.server { forget() }
    }

    enum DeletionFailure: LocalizedError {
        case verify, lastAdmin, server(String?)

        var errorDescription: String? {
            switch self {
            case .verify: String(localized: "settings.account.deleteAccount.verifyFailed")
            case .lastAdmin: String(localized: "settings.account.deleteAccount.lastAdmin")
            case .server(let message): message ?? String(localized: "settings.account.deleteAccount.failed")
            }
        }
    }

    func deletionStepUp(email: Bool = false) async throws -> StepUpService.Challenge {
        try await AccountDeletionService(api: api).stepUp(email: email, server: server)
    }

    /// Deletes the account on the server, then wipes it from this device, which also signs the watch out.
    func deleteAccount(code: String? = nil, passkey: WebAuthn.AuthenticationCredential? = nil) async throws {
        do {
            try await AccountDeletionService(api: api).delete(code: code, passkey: passkey, server: server)
        } catch ApiError.status(403, _) {
            throw DeletionFailure.verify
        } catch ApiError.status(409, _) {
            throw DeletionFailure.lastAdmin
        } catch {
            throw DeletionFailure.server((error as? ApiError)?.message)
        }
        await MangroveStore.shared.signOut()
        end()
    }

    /// Ends the session here without asking the server, for a session already signed out there.
    func endLocalSession() {
        end()
    }

    /// The profile after an edit, so every view showing it changes at once.
    func updateName(firstName: String?, lastName: String?) {
        guard let me else { return }
        setUser(me.with(firstName: .some(firstName), lastName: .some(lastName)))
    }

    /// The new photo, shown at once rather than fetched back; nil removes it.
    func updatePicture(_ url: String?, image: UIImage?) {
        guard let me else { return }
        let user = me.with(picture: .some(url))
        self.me = user
        cachedUser = user
        picture = image
    }

    private var onboardingFinishedHere = false

    var needsOnboarding: Bool {
        #if DEBUG
        if LaunchOptions.onboarding != nil, me != nil { return !onboardingFinishedHere }
        #endif
        return confirmedByServer && (me?.needsOnboarding ?? false)
    }

    /// Whether `me` came from the server this launch; a cached user never opens onboarding.
    private var confirmedByServer = false

    /// The server's timestamp, or the device's when the post failed, so onboarding still gives way to the map.
    func completeOnboarding(at timestamp: String) {
        onboardingFinishedHere = true
        guard let me else { return }
        setUser(me.with(onboardingCompletedAt: .some(.some(timestamp))))
    }

    private func begin(_ session: SignedIn) {
        storage.setToken(session.token, for: server)
        api.setSessionToken(session.token, for: server)
        isSignedIn = true
        setUser(session.user)
        confirmedByServer = true
        onUser?(session.user)
        Task { if let ids = try? await service.permissions() { setPermissions(ids) } }
    }

    /// The server's verdict: the session is already gone there.
    private func end() {
        userCache.clear(server: server, userId: me?.id)
        forget()
    }

    private func forget() {
        confirmedByServer = false
        permissions = []
        me = nil
        picture = nil
        isSignedIn = false
        onUser?(nil)
    }

    /// A 401 from any other server changes nothing.
    private func unauthorized(by server: URL) {
        guard server == self.server, isSignedIn else { return }
        #if DEBUG
        if LaunchOptions.adminFixture { return }
        #endif
        end()
    }

    private func setUser(_ user: User) {
        let pictureChanged = user.picture != me?.picture
        me = user
        cachedUser = user
        if pictureChanged { loadPicture(of: user) }
    }

    private func setPermissions(_ ids: [String]) {
        permissions = Set(ids)
        cachedPermissions = permissions
    }

    private func loadPicture(of user: User) {
        guard let url = user.pictureURL else { return picture = nil }
        Task {
            let image = try? await service.picture(from: url)
            if me?.pictureURL == url { picture = image }
        }
    }

    private var cachedUserKey: String { "parchment-user:\(server.absoluteString)" }

    private var cachedPermissionsKey: String { "parchment-permissions:\(server.absoluteString)" }

    private var cachedPermissions: Set<String> {
        get { Set(defaults.stringArray(forKey: cachedPermissionsKey) ?? []) }
        set { defaults.set(newValue.isEmpty ? nil : newValue.sorted(), forKey: cachedPermissionsKey) }
    }

    private var cachedUser: User? {
        get { defaults.data(forKey: cachedUserKey).flatMap { try? JSONDecoder().decode(User.self, from: $0) } }
        set { defaults.set(newValue.flatMap { try? JSONEncoder().encode($0) }, forKey: cachedUserKey) }
    }
}
