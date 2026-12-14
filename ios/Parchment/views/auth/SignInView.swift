import ParchmentKit
import SwiftUI

struct SignInView: View {
    private enum Step: Equatable {
        case email
        case code(email: String)
    }

    @State private var step = SignInView.initialStep
    @State private var hinge = Hinge()
    @State private var occlusions: [CGRect] = []

    var body: some View {
        GeometryReader { geometry in
            let room = hinge.pageRoom(in: geometry.size)
            ScrollView {
                VStack(spacing: 20) {
                    VStack(spacing: 24) {
                        header
                        switch step {
                        case .email:
                            SignInForm { step = .code(email: $0) }
                                .transition(.blurReplace)
                        case .code(let email):
                            OtpForm(email: email) { step = .email }
                                .transition(.blurReplace)
                        }
                    }
                    .padding(24)
                    .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 28, style: .continuous))
                    .animation(.smooth, value: step)

                    Text("auth.signIn.termsAndPrivacy")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }
                .frame(maxWidth: 420)
                .padding(16)
                .frame(maxWidth: .infinity, minHeight: room.height)
            }
            .scrollDismissesKeyboard(.interactively)
            .scrollBounceBehavior(.basedOnSize)
            .frame(width: room.width, height: room.height)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
        .readsReservedRegions(hinge: $hinge, occlusions: $occlusions)
        .background(Color(.systemGroupedBackground))
    }

    private var header: some View {
        VStack(spacing: 6) {
            Image("ParchmentLogo")
                .resizable()
                .scaledToFit()
                .frame(width: 56, height: 56)
                .foregroundStyle(.primary)
                .accessibilityLabel(Text(verbatim: AppInfo.nameShort))
                .padding(.bottom, 6)
            Text(verbatim: AppInfo.name)
                .font(.title2.bold())
            Text("taglines.short")
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .multilineTextAlignment(.center)
    }

    private static var initialStep: Step {
        #if DEBUG
        if LaunchOptions.route == "signin-code" { return .code(email: "magellan@parchment.app") }
        #endif
        return .email
    }
}
