import ParchmentKit
import SwiftUI

/// Where Start was, when location is off or only approximate: what's wrong and Open Settings, inline.
struct LocationBlockedNotice: View {
    let blocker: GuidanceStarter.Blocker

    @Environment(\.openURL) private var openURL

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "location.slash.fill").foregroundStyle(.secondary)
            Text(verbatim: t(blocker == .denied ? "guidance.background.permission.deniedTitle" : "guidance.background.permission.preciseTitle"))
                .font(.subheadline)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button {
                if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
            } label: {
                Text("guidance.background.openSettings").font(.subheadline.weight(.semibold))
            }
            .buttonStyle(.borderless)
        }
        .frame(minHeight: 44)
    }
}
