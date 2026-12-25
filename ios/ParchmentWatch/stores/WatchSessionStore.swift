import Foundation
import Observation
import ParchmentKit

/// The watch's own session (31a, 31j): from the phone, a code or email, kept in the watch's Keychain, never a copy of the
/// phone's.
@Observable
final class WatchSessionStore {
    static let shared = WatchSessionStore()

    enum State: Equatable {
        case signedOut
        /// Asked the phone; waiting for it to sign in.
        case waitingForPhone
        /// A session arrived: *Signing in as {handle}*, briefly.
        case signingIn(handle: String)
        case signedIn
    }

    /// What's kept beside the token: no secret in here.
    private struct Stored: Codable {
        var server: URL
        var sessionId: String
        var handle: String?
    }

    private(set) var state: State = .signedOut
    private(set) var server: URL = AppInfo.defaultServer.url
    private(set) var handle: String?

    @ObservationIgnored let api = ApiClient(timeout: 10)
    @ObservationIgnored private let tokens = SharedSessionStore()
    @ObservationIgnored private var askedAfterUnauthorized = false
    @ObservationIgnored var onSignedOut: () -> Void = {}

    private static let file = "watch-session.json"
    /// The phone makes the watch a session before it answers, which takes longer than other commands.
    static let phoneSignInTimeout: Duration = .seconds(15)
    /// How long *Signing in as …* stays before home.
    static let greeting: Duration = .seconds(1.5)

    init() {
        api.onUnauthorized = { [weak self] _ in Task { @MainActor in self?.unauthorized() } }
        #if DEBUG
        // `-watch-server <url>`: where a signed-out watch signs in, e.g. the native test server.
        if let debugServer = UserDefaults.standard.string(forKey: "watch-server").flatMap(URL.init(string:)) {
            server = debugServer
            api.baseURL = debugServer
        }
        #endif
        restore()
    }

    var isSignedIn: Bool {
        switch state {
        case .signedIn, .signingIn: true
        case .signedOut, .waitingForPhone: false
        }
    }

    private func restore() {
        guard let data = AppGroup.read(Self.file), let stored = try? JSONDecoder().decode(Stored.self, from: data),
              let token = tokens.token(for: stored.server) else { return }
        server = stored.server
        handle = stored.handle
        api.baseURL = stored.server
        api.setSessionToken(token, for: stored.server)
        state = .signedIn
    }

    /// A session from the phone or a code.
    func adopt(_ session: WatchSession) {
        WatchDevice.adopt(session.deviceId)
        tokens.setToken(session.token, for: session.server)
        try? AppGroup.write(JSONEncoder().encode(Stored(server: session.server, sessionId: session.sessionId, handle: session.handle)), to: Self.file)
        server = session.server
        handle = session.handle
        api.baseURL = session.server
        api.setSessionToken(session.token, for: session.server)
        askedAfterUnauthorized = false
        WatchKeysStore.shared.signedIn()
        guard state != .signedIn else { return }
        state = .signingIn(handle: session.handle ?? "")
        Task {
            try? await Task.sleep(for: Self.greeting)
            if case .signingIn = state { state = .signedIn }
        }
    }

    /// *Sign in on your phone*: the phone answers with a session, or opens its own sign-in.
    func signInOnPhone() async {
        state = .waitingForPhone
        switch await PhoneLink.shared.send(.requestSession(WatchDevice.hello), timeout: Self.phoneSignInTimeout) {
        case .session(let session)?: adopt(session)
        case .error(.signedOut)?: break
        default: state = .signedOut
        }
    }

    func cancelWaiting() {
        if state == .waitingForPhone { state = .signedOut }
    }

    /// Signing out here ends only this watch's session; the phone stays signed in.
    func signOut() async {
        _ = try? await api.delete("/auth/sessions")
        wipe()
    }

    /// Signed out elsewhere: the phone signed out, or this session was revoked.
    func wipe() {
        tokens.setToken(nil, for: server)
        api.setSessionToken(nil, for: server)
        AppGroup.remove(Self.file)
        handle = nil
        state = .signedOut
        onSignedOut()
    }

    /// A 401 ends the session here, then asks the phone for a new one, once, if there's one to ask.
    private func unauthorized() {
        guard isSignedIn else { return }
        wipe()
        guard !askedAfterUnauthorized, PhoneLink.shared.isReachable else { return }
        askedAfterUnauthorized = true
        Task { await signInOnPhone() }
    }

    #if DEBUG
    /// `signing-in` and `waiting` hold those states for their screenshots; any other fixture with a context signs in.
    func useFixture(_ name: String) {
        switch name {
        case "signing-in": state = .signingIn(handle: WatchFixture.session().handle ?? "")
        case "waiting": state = .waitingForPhone
        default:
            guard WatchFixture.context(name) != nil || name == "watch-only" else { return }
            adopt(WatchFixture.session())
            state = .signedIn
        }
    }
    #endif
}
