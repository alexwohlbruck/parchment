import SwiftUI

/// `LocationShareToggle.vue` with `ShareDurationMenu.vue`, as Find My's Share My Location: turning the switch on asks
/// how long, and only a choice commits; turning it off stops at once.
struct ShareLocationRow: View {
    let friend: Friendship
    /// The detail page's version: the status line under the title opens the choice too.
    var detailed = false

    @State private var choosing = false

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
                if let line = secondLine {
                    if detailed, isOn {
                        Button { choosing = true } label: {
                            HStack(spacing: 3) {
                                Text(verbatim: line)
                                Image(systemName: "chevron.down").imageScale(.small)
                            }
                        }
                        .buttonStyle(.plain)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    } else {
                        Text(verbatim: line)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            Spacer(minLength: 8)
            if saving {
                ProgressView()
            } else if !detailed, let left = ShareDuration.formatTimeLeft(config?.expiry, now: sharing.tick) {
                Button(left) { choosing = true }
                    .buttonStyle(.plain)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .accessibilityLabel(Text("friends.sharing.change"))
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

    private var secondLine: String? {
        if unavailable { return t("friends.remoteLocationUnavailable") }
        guard isOn else { return detailed ? t("friends.detail.sharingDisabled") : nil }
        var parts: [String] = []
        if detailed { parts.append(ShareDuration.formatStatus(config?.expiry, now: sharing.tick)) }
        if !sharing.keepsSharingWhenClosed {
            parts.append(t("backgroundLocation.sharing.stopsWhenClosed"))
        } else if detailed {
            parts.append(t("backgroundLocation.sharing.continuesWhenClosed"))
        }
        return parts.isEmpty ? nil : parts.joined(separator: "\n")
    }

    private func toggle(_ on: Bool) {
        if on { choosing = true } else { Task { await sharing.stop(friend.friendHandle) } }
    }
}
