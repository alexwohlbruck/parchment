import Foundation
import ParchmentKit
import Testing
@testable import Parchment

/// Ports `onboarding.test.ts`, `onboarding-dialog.test.ts` and `openstreetmap-step.test.ts`.
struct OnboardingTests {
    private func user(_ json: String) throws -> User {
        try JSONDecoder().decode(User.self, from: Data(json.utf8))
    }

    @Test func onlyAServerSaidNullNeedsOnboarding() throws {
        #expect(try user(#"{"id":"1","email":"a@b.c","onboardingCompletedAt":null}"#).needsOnboarding)
        #expect(try !user(#"{"id":"1","email":"a@b.c","onboardingCompletedAt":"2026-01-01T00:00:00Z"}"#).needsOnboarding)
        #expect(try !user(#"{"id":"1","email":"a@b.c"}"#).needsOnboarding)
    }

    @Test func theCacheKeepsWhetherTheServerSaid() throws {
        let pending = try user(#"{"id":"1","email":"a@b.c","onboardingCompletedAt":null}"#)
        #expect(try JSONDecoder().decode(User.self, from: JSONEncoder().encode(pending)).needsOnboarding)
        let unknown = try user(#"{"id":"1","email":"a@b.c"}"#)
        #expect(try JSONDecoder().decode(User.self, from: JSONEncoder().encode(unknown)).onboardingCompletedAt == nil)
        #expect(!pending.with(onboardingCompletedAt: .some("2026-01-01")).needsOnboarding)
        #expect(pending.with(firstName: .some("Ada")).needsOnboarding)
    }

    @Test func stepsFollowTheServersKeys() {
        #expect(OnboardingStep.steps(needsKeys: false, passkeysOffered: true) == [.welcome, .profile, .theme, .openstreetmap])
        #expect(OnboardingStep.steps(needsKeys: true, passkeysOffered: true)
            == [.welcome, .profile, .theme, .recoveryKey, .passkey, .openstreetmap])
        #expect(OnboardingStep.steps(needsKeys: true, passkeysOffered: false) == [.welcome, .profile, .theme, .recoveryKey, .openstreetmap])
    }

    @Test func integrationsComeLastForASubscriber() {
        #expect(OnboardingStep.steps(needsKeys: false, passkeysOffered: true, integrationsOffered: true)
            == [.welcome, .profile, .theme, .openstreetmap, .integrations])
        #expect(OnboardingStep.integrations.action(isLast: true, osmConnected: false) == .finish)
        #expect(OnboardingStep.openstreetmap.action(isLast: false, osmConnected: true) == .next)
    }

    @Test func freeIntegrationsAreSetUpOnceWithEveryCapability() {
        func definition(_ id: String) -> IntegrationDefinition {
            IntegrationDefinition(id: id, name: id, color: nil, paid: false, cloud: false, scope: [.user], capabilities: ["search", "geocoding"],
                                  configSchema: "", authType: nil, supportedSchemes: nil)
        }
        let configured = [ConfiguredIntegration(integrationId: "wikidata", config: nil, scheme: nil, capabilities: nil)]
        let requests = OnboardingIntegrations.toConfigure([definition("nominatim"), definition("wikidata"), definition("google")],
                                                          configured: configured)
        #expect(requests.map(\.integrationId) == ["nominatim"])
        #expect(requests.first?.config == ["host": "https://nominatim.openstreetmap.org"])
        #expect(requests.first?.capabilities == [.init(id: "search", active: true), .init(id: "geocoding", active: true)])
    }

    @Test func resumesBySavedIdElseAtTheStart() {
        let steps = OnboardingStep.steps(needsKeys: true, passkeysOffered: true)
        #expect(OnboardingStep.resumeIndex(saved: "recovery-key", in: steps) == 3)
        #expect(OnboardingStep.resumeIndex(saved: "nonexistent", in: steps) == 0)
        #expect(OnboardingStep.resumeIndex(saved: nil, in: steps) == 0)
        #expect(OnboardingStep.resumeIndex(saved: "passkey", in: OnboardingStep.steps(needsKeys: false, passkeysOffered: true)) == 0)
    }

    @Test func theActionNamesWhatHappens() {
        #expect(OnboardingStep.welcome.action(isLast: false, osmConnected: false) == .start)
        #expect(OnboardingStep.theme.action(isLast: false, osmConnected: false) == .next)
        #expect(OnboardingStep.passkey.action(isLast: false, osmConnected: false) == .skipPasskey)
        #expect(OnboardingStep.openstreetmap.action(isLast: true, osmConnected: false) == .skipOpenStreetMap)
        #expect(OnboardingStep.openstreetmap.action(isLast: true, osmConnected: true) == .finish)
        #expect(OnboardingStep.Action.skipOpenStreetMap.isQuiet && !OnboardingStep.Action.finish.isQuiet)
    }

    @Test func usernameFollowsTheNames() {
        #expect(OnboardingProfile.autoAlias(firstName: "Christopher", lastName: "Columbus") == "christophercolumbus")
        #expect(OnboardingProfile.autoAlias(firstName: "Alice", lastName: "") == "alice")
        #expect(OnboardingProfile.autoAlias(firstName: "Mary Jane", lastName: "Watson") == "maryjanewatson")
        #expect(OnboardingProfile.autoAlias(firstName: "", lastName: "") == "")
    }

    @Test func usernameRule() {
        for valid in ["alice", "bob_123", "ABC", "a_B_3", String(repeating: "a", count: 30)] { #expect(Handle.isValidAlias(valid)) }
        for invalid in ["ab", String(repeating: "a", count: 31), "has space", "has-dash", "has.dot", "@mention", ""] {
            #expect(!Handle.isValidAlias(invalid))
        }
    }

    @Test func placeholderAvatarIsSeededByTheUsername() {
        #expect(OnboardingProfile.placeholderAvatar(alias: "") == OnboardingProfile.columbusAvatar)
        #expect(OnboardingProfile.placeholderAvatar(alias: "testuser").contains("seed=testuser"))
        #expect(OnboardingProfile.placeholderAvatar(alias: "user name").contains("seed=user%20name"))
    }

    @Test func profileSendsAGeneratedPictureOnlyWhenGiven() throws {
        let with = try JSONSerialization.jsonObject(with: JSONEncoder().encode(ProfileUpdate(firstName: "Ada", lastName: "", picture: "https://x"))) as? [String: Any]
        #expect(with?["picture"] as? String == "https://x")
        let without = try JSONSerialization.jsonObject(with: JSONEncoder().encode(ProfileUpdate(firstName: "Ada", lastName: ""))) as? [String: Any]
        #expect(without?["picture"] == nil)
    }

    @Test func openStreetMapCallbackOutcome() {
        #expect(OsmConnectService.outcome(of: URL(string: "https://map.parchment.app/oauth/osm.html?status=connected")!) == .connected)
        #expect(OsmConnectService.outcome(of: URL(string: "https://map.parchment.app/oauth/osm.html?status=error&message=Nope")!) == .failed("Nope"))
        #expect(OsmConnectService.outcome(of: URL(string: "https://map.parchment.app/oauth/osm.html?status=error")!) == .failed(nil))
    }
}
