import ParchmentKit
import SwiftUI

/// The map buttons during guidance (`GuidanceMapButtons.vue`), a glass column at the bottom right: Sound cycles All,
/// Alerts only and Silent; Overview shows the whole route; Camera steps through the views while following, and reads
/// Resume while the camera is free or in overview.
struct GuidanceMapButtons: View {
    let camera: GuidanceCamera
    let mode: String
    /// The dash's larger buttons, for a roomy window.
    var large = false

    @Bindable private var settings = GuidanceSettingsStore.shared

    var body: some View {
        GlassEffectContainer(spacing: large ? 12 : 8) {
            VStack(spacing: large ? 12 : 8) {
                button(soundIcon, label: t("guidance.sound.\(settings.soundMode(mode).rawValue)")) {
                    settings.cycleSound(mode)
                }
                button(camera.state == .overview ? "point.topright.arrow.triangle.backward.to.point.bottomleft.scurvepath.fill"
                                                 : "point.topright.arrow.triangle.backward.to.point.bottomleft.scurvepath",
                       label: t("guidance.camera.overview")) { camera.toggleOverview() }
                // One button that changes, never a swap: glass inserted into a container traps on iOS 26.
                let following = camera.state == .following
                button(following ? modeIcon : "location.north.line.fill",
                       label: following ? t("guidance.camera.modes.\(camera.effectiveMode.rawValue)") : t("guidance.camera.resume")) {
                    if following { camera.cycleMode() } else { camera.resume() }
                }
            }
        }
        .animation(.smooth, value: camera.state)
    }

    private var soundIcon: String {
        switch settings.soundMode(mode) {
        case .all: "speaker.wave.2.fill"
        case .alerts: "exclamationmark.bubble.fill"
        case .silent: "speaker.slash.fill"
        }
    }

    private var modeIcon: String {
        switch camera.effectiveMode {
        case .follow3d: "cube"
        case .headingUp: "location.north.circle"
        case .northUp: "location.north.line"
        }
    }

    private func button(_ systemImage: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font((large ? Font.title2 : .title3).weight(.medium))
                .contentTransition(.symbolEffect(.replace))
                .frame(width: large ? 64 : 48, height: large ? 64 : 48)
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .accessibilityLabel(Text(label))
    }
}
