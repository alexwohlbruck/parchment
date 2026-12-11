import SwiftUI

/// Settings → Behavior → Location sharing (20h-d), beside Location history.
struct LocationSharingSection: View {
    var body: some View {
        SettingsSection("settings.behavior.locationSharing.title", id: "location-sharing") {
            NotifyOnLookToggle(settingsIcon: true)
        }
    }
}

/// "Let me know when friends check my location", with what it does and why it may not work yet.
struct NotifyOnLookToggle: View {
    var settingsIcon = false

    private let sharing = LocationSharingStore.shared
    private let devices = DevicesStore.shared

    var body: some View {
        Toggle(isOn: Binding(get: { sharing.notifyOnLook }, set: { on in Task { await sharing.setNotifyOnLook(on) } })) {
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    Text("friends.looks.setting")
                    Text("friends.looks.settingDescription")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    if sharing.notifyOnLook, !devices.hasPushRoute {
                        Text("friends.looks.needsPush").font(.footnote).foregroundStyle(.orange)
                    }
                    if sharing.notifyOnLook, sharing.notificationsOff {
                        Text("friends.looks.notificationsOff").font(.footnote).foregroundStyle(.orange)
                        Button("backgroundLocation.settings.open") { sharing.openSettings() }
                            .font(.footnote)
                            .buttonStyle(.borderless)
                    }
                }
            } icon: {
                if settingsIcon { SettingsIcon(systemImage: "eye") } else { Image(systemName: "eye") }
            }
        }
    }
}
