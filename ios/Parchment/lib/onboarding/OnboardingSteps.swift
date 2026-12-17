import Foundation
import ParchmentKit

/// The onboarding steps and their rules, as `OnboardingDialog.vue` and `ProfileSetupStep.vue` decide them.
nonisolated enum OnboardingStep: String, CaseIterable, Hashable, Sendable {
    case welcome, profile, theme
    case recoveryKey = "recovery-key"
    case passkey, openstreetmap, integrations

    /// Recovery words only while the server has no keys; the passkey offer goes with them, where passkeys work.
    /// Integrations last, for a subscriber on a server that bills.
    static func steps(needsKeys: Bool, passkeysOffered: Bool, integrationsOffered: Bool = false) -> [OnboardingStep] {
        var steps: [OnboardingStep] = [.welcome, .profile, .theme]
        if needsKeys {
            steps.append(.recoveryKey)
            if passkeysOffered { steps.append(.passkey) }
        }
        steps.append(.openstreetmap)
        if integrationsOffered { steps.append(.integrations) }
        return steps
    }

    /// The saved step's place, or the start when it's gone from the list.
    static func resumeIndex(saved: String?, in steps: [OnboardingStep]) -> Int {
        saved.flatMap { id in steps.firstIndex { $0.rawValue == id } } ?? 0
    }

    enum Action: Equatable {
        case start, next, finish, skipPasskey, skipOpenStreetMap

        /// Skips are quiet; everything else is the prominent action.
        var isQuiet: Bool { self == .skipPasskey || self == .skipOpenStreetMap }

        var titleKey: String {
            switch self {
            case .start: "onboarding.welcome.start"
            case .next: "general.continue"
            case .finish: "onboarding.finish"
            case .skipPasskey: "settings.identity.recoveryKey.passkeyOffer.skipForNow"
            case .skipOpenStreetMap: "onboarding.openstreetmap.skip"
            }
        }
    }

    func action(isLast: Bool, osmConnected: Bool) -> Action {
        switch self {
        case .passkey: .skipPasskey
        case .openstreetmap where !osmConnected: .skipOpenStreetMap
        case .welcome where !isLast: .start
        default: isLast ? .finish : .next
        }
    }
}

/// `IntegrationsSetupStep.vue`: the free integrations, set up on the user's behalf and listed first.
nonisolated enum OnboardingIntegrations {
    static let defaultConfigs: [String: [String: String]] = [
        "nominatim": ["host": "https://nominatim.openstreetmap.org"],
        "overpass": ["host": "https://overpass-api.de/api/interpreter"],
        "wikidata": [:], "wikipedia": [:], "wikimedia": [:],
    ]

    static func isFree(_ id: String) -> Bool { defaultConfigs[id] != nil }

    /// The free integrations the user hasn't configured, each with every capability on.
    static func toConfigure(_ available: [IntegrationDefinition], configured: [ConfiguredIntegration]) -> [IntegrationCreate] {
        let have = Set(configured.map(\.integrationId))
        return available.filter { isFree($0.id) && !have.contains($0.id) }.map { integration in
            IntegrationCreate(integrationId: integration.id, config: defaultConfigs[integration.id] ?? [:],
                              capabilities: integration.capabilities.map { .init(id: $0, active: true) })
        }
    }

    /// `subscriptions/config` and the session's subscription: the step shows to subscribers where billing is on.
    struct Offer: Decodable {
        let billingEnabled: Bool
    }

    struct Access: Decodable {
        struct Subscription: Decodable { let hasSubscription: Bool }
        let subscription: Subscription?
    }
}

nonisolated enum OnboardingProfile {
    /// The username that follows the names until the user types their own.
    static func autoAlias(firstName: String, lastName: String) -> String {
        (firstName + lastName).filter { !$0.isWhitespace }.lowercased()
    }

    static let columbusAvatar = "https://api.dicebear.com/9.x/open-peeps/svg?seed=f&accessories=eyepatch&skinColor=d08b5b&accessoriesProbability=100&face=driven&facialHair=moustache1&facialHairProbability=100&head=hatHip&backgroundColor=b6e3f4"

    /// Saved as the picture when the user picks none.
    static func placeholderAvatar(alias: String) -> String {
        guard !alias.isEmpty else { return columbusAvatar }
        let seed = alias.addingPercentEncoding(withAllowedCharacters: .uriComponentAllowed) ?? alias
        return "https://api.dicebear.com/9.x/open-peeps/svg?seed=\(seed)&backgroundColor=b6e3f4,c0aede,d1d4f9,ffd5dc,ffdfbf"
    }
}

private nonisolated extension CharacterSet {
    /// `encodeURIComponent`'s unescaped set.
    static let uriComponentAllowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()")
}
