import ParchmentKit
import SwiftUI

/// *Use a code* (31a): the code in two groups of three, and where to enter it.
struct CodeSignInView: View {
    @State private var codes = DeviceCodeStore()

    var body: some View {
        ScrollView {
            VStack(spacing: 8) {
                switch codes.state {
                case .loading:
                    ProgressView()
                case .showing(let grant):
                    Text(verbatim: grant.grouped)
                        .font(.title)
                        .monospaced()
                        .accessibilityLabel(grant.userCode.map(String.init).joined(separator: " "))
                    Text(t("watch.signIn.codeHint"))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                case .expired:
                    Text(t("watch.signIn.expired"))
                        .multilineTextAlignment(.center)
                    Button(t("watch.signIn.newCode"), action: codes.start)
                        .buttonStyle(.glassProminent)
                        .handGestureShortcut(.primaryAction)
                case .failed:
                    Text(t("offline.emptyState.title"))
                        .multilineTextAlignment(.center)
                    Button(t("offline.retry"), action: codes.start)
                        .buttonStyle(.glassProminent)
                        .handGestureShortcut(.primaryAction)
                }
            }
        }
        .onAppear(perform: codes.start)
        .onDisappear(perform: codes.stop)
    }
}
