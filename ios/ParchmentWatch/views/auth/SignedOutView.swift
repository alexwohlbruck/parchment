import ParchmentKit
import SwiftUI

/// Signed out (31a, 31j): from the phone when one is in reach, else by email or a code, with no other device needed.
struct SignedOutView: View {
    @State private var link = PhoneLink.shared
    @State private var page: Page? = {
        #if DEBUG
        switch LaunchFixture.screen {
        case "code": .code
        case "email": .email
        default: nil
        }
        #else
        nil
        #endif
    }()

    private enum Page: Hashable { case code, email }

    private var phoneInReach: Bool { link.isReachable && link.hasPhoneApp }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    VStack {
                        Image("ParchmentLogo")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 40, height: 40)
                            .accessibilityHidden(true)
                        Text(verbatim: AppInfo.nameShort)
                            .font(.title3)
                        Text(t("watch.signIn.title"))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                    }
                    if phoneInReach {
                        Button {
                            Task { await WatchSessionStore.shared.signInOnPhone() }
                        } label: {
                            Label(t("watch.signIn.onPhone"), systemImage: "iphone")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.glassProminent)
                        .handGestureShortcut(.primaryAction)
                        emailButton.buttonStyle(.glass)
                    } else {
                        emailButton
                            .buttonStyle(.glassProminent)
                            .handGestureShortcut(.primaryAction)
                    }
                    Button {
                        page = .code
                    } label: {
                        Text(t("watch.signIn.useCode"))
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.glass)
                }
            }
            .navigationDestination(item: $page) { page in
                switch page {
                case .code: CodeSignInView()
                case .email: EmailSignInView()
                }
            }
        }
    }

    private var emailButton: some View {
        Button {
            page = .email
        } label: {
            Label(t("watch.signIn.useEmail"), systemImage: "envelope")
                .frame(maxWidth: .infinity)
        }
    }
}

/// While the phone signs the watch in.
struct SignInProgressView: View {
    let text: String
    var cancel: (() -> Void)?

    var body: some View {
        NavigationStack {
            VStack(spacing: 8) {
                ProgressView()
                Text(text)
                    .multilineTextAlignment(.center)
            }
            .toolbar {
                if let cancel {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(t("general.cancel"), systemImage: "xmark", action: cancel)
                    }
                }
            }
        }
    }
}
