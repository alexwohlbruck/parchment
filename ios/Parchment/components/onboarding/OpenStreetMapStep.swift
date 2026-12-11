import SwiftUI

/// `OpenStreetMapStep.vue`: sign in to contribute, or skip. Connecting moves on by itself.
struct OpenStreetMapStep: View {
    @Environment(\.webAuthenticationSession) private var webAuthentication
    @State private var connecting = false
    @State private var error: String?

    private let store = OnboardingStore.shared
    private let auth = AuthStore.shared
    private let integrations = IntegrationsStore.shared
    private let service = OsmConnectService()

    private var connectedName: String? { integrations.osmDisplayName }
    private var offered: Bool { OsmConnectService.isOffered(server: auth.server) }

    var body: some View {
        OnboardingPage {
            OnboardingHeader(title: "onboarding.openstreetmap.title", description: "onboarding.openstreetmap.description",
                             systemImage: "map")
            VStack(alignment: .leading, spacing: 20) {
                benefit("onboarding.openstreetmap.notesTitle", systemImage: "mappin.and.ellipse")
                benefit("onboarding.openstreetmap.editsTitle", systemImage: "pencil")
            }
            .padding(.horizontal, 12)
            if let connectedName {
                HStack(spacing: 12) {
                    Image(systemName: "checkmark.circle.fill").font(.title2).foregroundStyle(.tint)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("onboarding.openstreetmap.connected").font(.subheadline.weight(.semibold))
                        if !connectedName.isEmpty {
                            Text(verbatim: connectedName).font(.subheadline).foregroundStyle(.secondary)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 12))
                .accessibilityElement(children: .combine)
            }
            if let error {
                Text(verbatim: error).font(.footnote).foregroundStyle(.red)
            }
        } actions: {
            if connectedName == nil, offered {
                PrimaryButton(title: "onboarding.openstreetmap.connect", busy: connecting, action: connect)
                    .disabled(connecting || store.finishing)
                OnboardingSkip(title: "onboarding.openstreetmap.skip")
            } else {
                OnboardingContinue(title: store.isLast ? "onboarding.finish" : "general.continue")
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task { await service.refresh(server: auth.server) }
    }

    private func benefit(_ title: LocalizedStringKey, systemImage: String) -> some View {
        HStack(spacing: 16) {
            Image(systemName: systemImage).font(.title3).foregroundStyle(.tint).frame(width: 32).accessibilityHidden(true)
            Text(title).font(.headline)
        }
    }

    private func connect() {
        connecting = true
        error = nil
        Task {
            defer { connecting = false }
            switch await service.connect(server: auth.server, session: webAuthentication) {
            case .connected: await store.advance()
            case .cancelled: break
            case .failed(let message): error = message ?? String(localized: "settings.integrations.osm.authError")
            }
        }
    }
}
