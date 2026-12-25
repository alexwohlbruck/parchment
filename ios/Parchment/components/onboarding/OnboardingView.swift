import SwiftUI

/// Onboarding in place of the shell: full screen on a phone, a centred card on wider windows, as a form sheet sits.
struct OnboardingScreen: View {
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    var body: some View {
        if sizeClass == .regular, verticalSizeClass == .regular {
            GeometryReader { window in
                OnboardingView()
                    .frame(width: min(620, window.size.width - 48), height: min(800, window.size.height - 64))
                    .clipShape(.rect(cornerRadius: 28, style: .continuous))
                    .shadow(color: .black.opacity(0.18), radius: 30, y: 12)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .background(Surface.opaque.page.ignoresSafeArea())
        } else {
            OnboardingView()
        }
    }
}

/// `OnboardingDialog.vue`: the first-run setup, a navigation stack with one pushed screen per step.
struct OnboardingView: View {
    @State private var banner: BannerMessage?

    private let store = OnboardingStore.shared
    private let identity = IdentityStore.shared

    var body: some View {
        NavigationStack(path: path) {
            page(store.steps[0])
                .navigationDestination(for: OnboardingStep.self) { page($0) }
        }
        .interactiveDismissDisabled()
        .transientBanner($banner)
        // The words step needs to know whether the server has keys, so the saved step waits for the identity.
        .task(id: identity.status == .loading) {
            await store.loadIntegrationsOffer()
            if identity.status != .loading { store.restore() }
        }
    }

    /// The pushed steps: everything after the first, up to the current one.
    private var path: Binding<[OnboardingStep]> {
        Binding {
            Array(store.steps.dropFirst().prefix(store.index))
        } set: { path in
            store.show(path.last ?? store.steps[0])
        }
    }

    @ViewBuilder
    private func page(_ step: OnboardingStep) -> some View {
        switch step {
        case .welcome: WelcomeStep()
        case .profile: ProfileSetupStep()
        case .theme: ThemeStep()
        case .recoveryKey:
            SetupWordsStep(banner: $banner) {
                OnboardingHeader(title: "onboarding.recoveryKey.title", description: "onboarding.recoveryKey.description",
                                 systemImage: "key.horizontal")
            } next: { Task { await store.advance() } }
            .onboardingWidth()
            .navigationBarTitleDisplayMode(.inline)
        case .passkey:
            PasskeyOffer(header: {
                OnboardingHeader(title: "onboarding.passkey.title", description: "onboarding.passkey.description",
                                 systemImage: "person.badge.key")
            }, standalone: false) { Task { await store.advance() } }
            .onboardingWidth()
            .navigationBarTitleDisplayMode(.inline)
        case .openstreetmap: OpenStreetMapStep()
        case .integrations: IntegrationsSetupStep()
        }
    }
}

/// `OnboardingHeader.vue`: a symbol over a centred title and line, as Apple's setup screens open.
struct OnboardingHeader<Art: View>: View {
    let title: LocalizedStringKey
    let description: LocalizedStringKey
    @ViewBuilder var art: Art

    var body: some View {
        VStack(spacing: 12) {
            art.padding(.bottom, 8)
            Text(title)
                .font(.largeTitle.bold())
                .multilineTextAlignment(.center)
                .accessibilityAddTraits(.isHeader)
            Text(description)
                .font(.body)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 12)
        .padding(.bottom, 8)
    }
}

extension OnboardingHeader where Art == OnboardingSymbol {
    init(title: LocalizedStringKey, description: LocalizedStringKey, systemImage: String) {
        self.init(title: title, description: description) { OnboardingSymbol(systemImage: systemImage) }
    }
}

struct OnboardingSymbol: View {
    let systemImage: String

    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: 56, weight: .regular))
            .foregroundStyle(.tint)
            .symbolRenderingMode(.hierarchical)
            .frame(height: 72)
            .accessibilityHidden(true)
    }
}

/// A step's page: header and content scrolling, actions pinned at the bottom, at a readable width on iPad.
struct OnboardingPage<Content: View, Actions: View>: View {
    @ViewBuilder var content: Content
    @ViewBuilder var actions: Actions

    var body: some View {
        StepLayout {
            content
        } actions: {
            actions
        }
        .onboardingWidth()
        .scrollBounceBehavior(.basedOnSize)
    }
}

extension View {
    /// A readable column in a wide window.
    func onboardingWidth() -> some View {
        frame(maxWidth: 560).frame(maxWidth: .infinity)
    }
}

extension OnboardingPage where Actions == OnboardingContinue {
    init(canContinue: Bool = true, validate: @escaping () async -> Bool = { true }, @ViewBuilder content: () -> Content) {
        self.init(content: content) { OnboardingContinue(title: nil, canContinue: canContinue, validate: validate) }
    }
}

/// The step's primary action: Get started, Continue or Finish, after the step's own check.
struct OnboardingContinue: View {
    /// Overrides the step's own label, for a step whose usual primary action isn't offered.
    var title: LocalizedStringKey?
    var canContinue = true
    var validate: () async -> Bool = { true }

    @State private var busy = false

    private let store = OnboardingStore.shared

    var body: some View {
        PrimaryButton(title: title ?? LocalizedStringKey(store.action.titleKey), busy: busy || store.finishing) {
            busy = true
            Task {
                defer { busy = false }
                if await validate() { await store.advance() }
            }
        }
        .disabled(!canContinue || busy || store.finishing)
    }
}

/// A quiet skip under the primary action, as Apple's "Set Up Later".
struct OnboardingSkip: View {
    let title: LocalizedStringKey

    private let store = OnboardingStore.shared

    var body: some View {
        Button(title) { Task { await store.advance() } }
            .buttonStyle(.borderless)
            .controlSize(.large)
            .disabled(store.finishing)
    }
}
