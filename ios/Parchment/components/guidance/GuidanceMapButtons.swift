import SwiftUI

/// The map buttons during guidance (`GuidanceMapButtons.vue`), a glass column at the bottom right: Sound cycles All,
/// Alerts only and Silent; Overview shows the whole route; Camera steps through the views while following, and reads
/// Resume while the camera is free or in overview.
struct GuidanceMapButtons: View {
    let camera: GuidanceCamera
    let mode: String

    @Bindable private var settings = GuidanceSettingsStore.shared

    var body: some View {
        GlassEffectContainer(spacing: 8) {
            VStack(spacing: 8) {
                button(soundIcon, label: LocalizedStringKey(String("guidance.sound.\(settings.soundMode(mode).rawValue)"))) {
                    settings.cycleSound(mode)
                }
                button(camera.state == .overview ? "point.topright.arrow.triangle.backward.to.point.bottomleft.scurvepath.fill"
                                                 : "point.topright.arrow.triangle.backward.to.point.bottomleft.scurvepath",
                       label: "guidance.camera.overview") { camera.toggleOverview() }
                if camera.state == .following {
                    button(modeIcon, label: LocalizedStringKey(String("guidance.camera.modes.\(camera.effectiveMode.rawValue)"))) {
                        camera.cycleMode()
                    }
                } else {
                    button("location.north.line.fill", label: "guidance.camera.resume") { camera.resume() }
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
        case .follow3d: "view.3d"
        case .headingUp: "location.north.circle"
        case .northUp: "location.north.line"
        }
    }

    private func button(_ systemImage: String, label: LocalizedStringKey, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.title3.weight(.medium))
                .contentTransition(.symbolEffect(.replace))
                .frame(width: 48, height: 48)
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .accessibilityLabel(Text(label))
    }
}
