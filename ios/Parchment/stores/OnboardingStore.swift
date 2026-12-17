import Foundation
import Observation
import ParchmentKit

/// The first-run setup's place, kept per server and user so a relaunch resumes it (`OnboardingDialog.vue`).
@Observable
final class OnboardingStore {
    static let shared = OnboardingStore()

    /// Where onboarding is, by id, so a list that grows under it keeps the user's place.
    private(set) var current: OnboardingStep = .welcome
    private(set) var finishing = false
    /// The integrations step, for a subscriber on a server that bills; nil until asked.
    private(set) var integrationsOffered: Bool?

    @ObservationIgnored private let auth: AuthStore
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let integrations: IntegrationsStore
    @ObservationIgnored private let service: UserService
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var restoredFor: String?

    init(auth: AuthStore = .shared, identity: IdentityStore = .shared, integrations: IntegrationsStore = .shared,
         service: UserService = UserService(), defaults: UserDefaults = .standard) {
        self.auth = auth
        self.identity = identity
        self.integrations = integrations
        self.service = service
        self.defaults = defaults
    }

    var steps: [OnboardingStep] {
        var needsKeys = identity.status == .needsSetup
        var passkeysOffered = PasskeyDomain.relyingParty(for: auth.server) != nil
        #if DEBUG
        if [OnboardingStep.recoveryKey.rawValue, OnboardingStep.passkey.rawValue].contains(LaunchOptions.onboarding) {
            needsKeys = true
            passkeysOffered = true
        }
        #endif
        return OnboardingStep.steps(needsKeys: needsKeys, passkeysOffered: passkeysOffered,
                                    integrationsOffered: integrationsOffered == true)
    }

    var index: Int { steps.firstIndex(of: current) ?? 0 }
    var isLast: Bool { index == steps.count - 1 }
    var action: OnboardingStep.Action { current.action(isLast: isLast, osmConnected: integrations.osmDisplayName != nil) }

    /// Resumes the saved step once per account; a debug launch may start anywhere.
    func restore() {
        guard let key = storageKey, restoredFor != key else { return }
        restoredFor = key
        #if DEBUG
        if let step = LaunchOptions.onboarding.flatMap(OnboardingStep.init(rawValue:)) { return current = step }
        #endif
        current = steps[OnboardingStep.resumeIndex(saved: defaults.string(forKey: key), in: steps)]
    }

    /// Asks once whether the server bills and the user subscribes; any failure leaves the step out.
    func loadIntegrationsOffer(api: ApiClient = .shared) async {
        guard integrationsOffered == nil else { return }
        async let config: OnboardingIntegrations.Offer? = try? await api.get("subscriptions/config")
        async let access: OnboardingIntegrations.Access? = try? await api.get("auth/sessions/current/permissions")
        let (billing, session) = await (config, access)
        integrationsOffered = billing?.billingEnabled == true && session?.subscription?.hasSubscription == true
    }

    /// The step a pushed screen shows; its own back gesture lands here as well as the Back button.
    func show(_ step: OnboardingStep) {
        current = step
        if let storageKey { defaults.set(step.rawValue, forKey: storageKey) }
    }

    /// Moves on, or finishes after the last step.
    func advance() async {
        let steps = steps
        guard let i = steps.firstIndex(of: current) else { return show(steps[0]) }
        if i + 1 < steps.count { show(steps[i + 1]) } else { await finish() }
    }

    func finish() async {
        guard !finishing else { return }
        finishing = true
        defer { finishing = false }
        let timestamp = (try? await service.completeOnboarding()) ?? ISO8601DateFormatter().string(from: .now)
        if let storageKey { defaults.removeObject(forKey: storageKey) }
        restoredFor = nil
        current = .welcome
        auth.completeOnboarding(at: timestamp)
    }

    private var storageKey: String? {
        auth.me.map { "onboarding-step:\(auth.server.absoluteString):\($0.id)" }
    }
}
