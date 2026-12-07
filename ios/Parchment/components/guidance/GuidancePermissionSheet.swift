import SwiftUI

/// The permission flow's sheets: the once-per-install explainer before the system prompt, and what to do when
/// location is off or only approximate. Each can be swiped away; none has a "Not now".
struct GuidancePermissionSheet: View {
    let prompt: GuidanceStarter.Prompt
    let starter: GuidanceStarter

    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: prompt == .explainer ? "location.fill" : "location.slash.fill")
                .font(.system(size: 34, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 72, height: 72)
                .background(prompt == .explainer ? Color.blue : Color.secondary, in: .circle)
                .padding(.top, 28)
            Text(verbatim: t(titleKey)).font(.title2.bold()).multilineTextAlignment(.center)
            Text(verbatim: t(bodyKey)).font(.body).foregroundStyle(.secondary).multilineTextAlignment(.center)
            Spacer(minLength: 8)
            Button {
                if prompt == .explainer {
                    starter.answerExplainer(true)
                } else if let url = URL(string: UIApplication.openSettingsURLString) {
                    openURL(url)
                    starter.prompt = nil
                }
            } label: {
                Text(verbatim: t(prompt == .explainer ? "guidance.background.permission.continue" : "guidance.background.openSettings"))
                    .font(.headline)
                    .frame(maxWidth: .infinity, minHeight: 50)
            }
            .buttonStyle(.glassProminent)
            .buttonBorderShape(.capsule)
        }
        .padding(.horizontal, 24)
        .padding(.bottom, 12)
        .presentationDetents([.medium])
        .onDisappear { if prompt == .explainer { starter.answerExplainer(false) } }
    }

    private var titleKey: String {
        switch prompt {
        case .explainer: "guidance.background.permission.title"
        case .denied: "guidance.background.permission.deniedTitle"
        case .precise: "guidance.background.permission.preciseTitle"
        }
    }

    private var bodyKey: String {
        switch prompt {
        case .explainer: "guidance.background.permission.body"
        case .denied: "guidance.background.permission.deniedBody"
        case .precise: "guidance.background.permission.preciseBody"
        }
    }
}
