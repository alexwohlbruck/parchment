import ParchmentKit
import SwiftUI

/// Signed out (31a): sign in from the phone, or with a code for a watch without one.
struct SignedOutView: View {
    @State private var showsCode = {
        #if DEBUG
        LaunchFixture.screen == "code"
        #else
        false
        #endif
    }()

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
                    Button {
                        Task { await WatchSessionStore.shared.signInOnPhone() }
                    } label: {
                        Label(t("watch.signIn.onPhone"), systemImage: "iphone")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.glassProminent)
                    .handGestureShortcut(.primaryAction)
                    Button {
                        showsCode = true
                    } label: {
                        Text(t("watch.signIn.useCode"))
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.glass)
                }
            }
            .navigationDestination(isPresented: $showsCode) { CodeSignInView() }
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
