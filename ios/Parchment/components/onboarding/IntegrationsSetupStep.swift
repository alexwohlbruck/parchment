import SwiftUI

/// `IntegrationsSetupStep.vue`: the integration catalog under onboarding's header, the free ones set up first and
/// listed at the top.
struct IntegrationsSetupStep: View {
    @State private var prepared = false

    var body: some View {
        Group {
            if prepared {
                IntegrationCatalogView(
                    scope: .user,
                    header: AnyView(OnboardingHeader(title: "onboarding.integrations.title",
                                                     description: "onboarding.integrations.description",
                                                     systemImage: "square.grid.2x2")),
                    pinned: OnboardingIntegrations.isFree)
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .safeAreaInset(edge: .bottom) {
            OnboardingContinue()
                .padding(.horizontal, 20)
                .padding(.vertical, 12)
                .onboardingWidth()
                .background(.bar)
        }
        .task { await configureFree() }
    }

    /// Non-critical: whatever fails stays for the user to set up by hand.
    private func configureFree() async {
        let service = SettingsBackends.integrations
        if let available = try? await service.available(), let configured = try? await service.configured() {
            for integration in OnboardingIntegrations.toConfigure(available, configured: configured) {
                _ = try? await service.create(IntegrationCreate(
                    integrationId: integration.id, config: OnboardingIntegrations.defaultConfigs[integration.id] ?? [:],
                    capabilities: integration.capabilities.map { .init(id: $0, active: true) }))
            }
        }
        prepared = true
    }
}
