import SwiftUI

/// `LocationShareToggle.vue` with `ShareDurationMenu.vue`, as Find My's Share My Location: turning the switch on asks
/// how long, and only a choice commits; turning it off stops at once.
struct ShareLocationRow: View {
    let friend: Friendship
    /// The detail page's version: the status line under the title opens the choice too.
    var detailed = false

    @State private var choosing = false
    @Environment(\.dynamicTypeSize) private var typeSize

    private let sharing = LocationSharingStore.shared

    private var config: LocationShareService.Config? { sharing.config(for: friend.friendHandle) }
    private var isOn: Bool { config != nil }
    private var isRemote: Bool { Handle.isRemote(friend.friendHandle, ourDomain: Handle.domain(of: IdentityStore.shared.handle ?? "")) }
    private var unavailable: Bool { isRemote && !isOn }
    private var saving: Bool { sharing.isSaving(friend.friendHandle) }

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "mappin")
                .foregroundStyle(isOn ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
                .frame(width: 24)
            VStack(alignment: .leading, spacing: 2) {
                Text(detailed ? "friends.detail.shareMyLocation" : "friends.locationSharing")
                if typeSize.isAccessibilitySize, !saving { timeLeft }
                if unavailable {
                    Text("friends.remoteLocationUnavailable").font(.footnote).foregroundStyle(.secondary)
                } else if detailed {
                    if isOn {
                        Button { choosing = true } label: {
                            HStack(spacing: 3) {
                                Text(verbatim: ShareDuration.formatStatus(config?.expiry, now: sharing.tick))
                                Image(systemName: "chevron.down").imageScale(.small)
                            }
                        }
                        .buttonStyle(.plain)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        BackgroundSharingLine()
                    } else {
                        Text("friends.detail.sharingDisabled").font(.footnote).foregroundStyle(.secondary)
                    }
                }
            }
            Spacer(minLength: 8)
            if saving {
                ProgressView()
            } else if !typeSize.isAccessibilitySize {
                timeLeft
            }
            Toggle(isOn: Binding(get: { isOn }, set: { toggle($0) })) {
                Text("friends.locationSharing")
            }
            .labelsHidden()
            .disabled(saving || unavailable)
        }
        .frame(minHeight: 44)
        .confirmationDialog(Text("friends.sharing.title"), isPresented: $choosing, titleVisibility: .visible) {
            ForEach(ShareDuration.allCases, id: \.self) { duration in
                Button(duration.label) { Task { await sharing.share(friend, for: duration) } }
            }
        }
    }

    @ViewBuilder
    private var timeLeft: some View {
        if !detailed, let left = ShareDuration.formatTimeLeft(config?.expiry, now: sharing.tick) {
            Button(left) { choosing = true }
                .buttonStyle(.plain)
                .font(.footnote)
                .foregroundStyle(.secondary)
                .accessibilityLabel(Text("friends.sharing.change"))
        }
    }

    private func toggle(_ on: Bool) {
        if on { choosing = true } else { Task { await sharing.stop(friend.friendHandle) } }
    }
}

/// Whether sharing outlives the app: without Always it stops when Parchment closes, and a tap opens Settings.
struct BackgroundSharingLine: View {
    private let sharing = LocationSharingStore.shared

    var body: some View {
        if sharing.keepsSharingWhenClosed {
            Text("backgroundLocation.sharing.continuesWhenClosed").font(.footnote).foregroundStyle(.secondary)
        } else {
            Button { sharing.openSettings() } label: {
                Text("backgroundLocation.sharing.stopsWhenClosed").font(.footnote).foregroundStyle(.orange)
            }
            .buttonStyle(.plain)
        }
    }
}
