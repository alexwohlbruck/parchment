import ActivityKit
import SwiftUI

/// The permission flow's sheets: the first-Start explainer, and what to do when location is off or only approximate.
/// Each can be swiped away; none has a "Not now".
struct GuidancePermissionSheet: View {
    let prompt: GuidanceStarter.Prompt
    let starter: GuidanceStarter

    @Environment(\.openURL) private var openURL
    @State private var height: CGFloat = 420

    var body: some View {
        VStack(spacing: 0) {
            Image(systemName: prompt == .explainer ? "location.fill" : "location.slash.fill")
                .font(.system(size: 30, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 64, height: 64)
                .background(prompt == .explainer ? Color.blue : Color.secondary, in: .circle)
                .padding(.top, 32)
            Text(verbatim: t(titleKey))
                .font(.title2.bold())
                .multilineTextAlignment(.center)
                .padding(.top, 16)
            Text(verbatim: t(bodyKey))
                .font(.body)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
            if prompt == .explainer { features.padding(.top, 24) }
            Button(action: primary) {
                Text(verbatim: t(needsSettings ? "guidance.background.openSettings" : "guidance.background.permission.continue"))
                    .font(.headline)
                    .frame(maxWidth: .infinity, minHeight: 50)
            }
            .buttonStyle(.glassProminent)
            .buttonBorderShape(.capsule)
            .padding(.top, 28)
        }
        .padding(.horizontal, 24)
        .padding(.bottom, 12)
        .fixedSize(horizontal: false, vertical: true)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        .presentationDetents([.height(height)])
        .onDisappear { if prompt == .explainer { starter.answerExplainer(false) } }
    }

    private var features: some View {
        VStack(alignment: .leading, spacing: 4) {
            if ActivityAuthorizationInfo().areActivitiesEnabled {
                feature("platter.filled.top.iphone", .green, "guidance.background.permission.liveActivity")
            }
            feature("location.fill", .blue, "guidance.background.permission.indicator")
            if starter.isLocationDenied {
                feature("location.slash.fill", .secondary, "guidance.background.permission.deniedBody")
            }
        }
    }

    private func feature(_ symbol: String, _ tint: Color, _ key: String) -> some View {
        HStack(spacing: 14) {
            Image(systemName: symbol)
                .font(.title3)
                .foregroundStyle(tint)
                .frame(width: 32)
            Text(verbatim: t(key))
                .font(.subheadline)
                .frame(maxWidth: .infinity, alignment: .leading)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, 4)
        .frame(minHeight: 44)
    }

    private var needsSettings: Bool { prompt != .explainer || starter.isLocationDenied }

    private func primary() {
        if needsSettings, let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
        if prompt == .explainer {
            starter.answerExplainer(!needsSettings)
        } else {
            starter.prompt = nil
        }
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
