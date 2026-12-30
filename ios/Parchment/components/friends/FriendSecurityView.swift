import ParchmentKit
import SwiftUI
import UIKit

/// The detail page's Security popover as a pushed page: the safety number to compare, verification, and both keys.
struct FriendSecurityView: View {
    let friend: Friendship

    @State private var verifying = false

    private let pins = FriendKeyPinsStore.shared
    private let identity = IdentityStore.shared

    private var record: FriendKeyPinsStore.Record? { pins.record(for: friend.friendHandle) }

    var body: some View {
        GroupedForm {
            if record?.status != .mismatch, let number = safetyNumber {
                Section {
                    Text(verbatim: number)
                        .font(.title2.monospacedDigit())
                        .frame(maxWidth: .infinity)
                        .textSelection(.enabled)
                    if record?.verified == true {
                        Label("friends.detail.verified", systemImage: "checkmark.shield")
                            .foregroundStyle(.green)
                    } else {
                        Button("friends.detail.markVerified", systemImage: "checkmark.shield") { verify() }
                            .disabled(verifying || record == nil)
                    }
                } header: {
                    Text("friends.detail.safetyNumber")
                } footer: {
                    Text(verbatim: t("friends.detail.safetyNumberDescription", ["name": friend.displayName]))
                }
            }
            keySection("friends.detail.encryptionKey", friend.friendEncryptionKey)
            keySection("friends.detail.signingKey", friend.friendSigningKey)
        }
        .navigationTitle("friends.detail.security")
        .navigationBarTitleDisplayMode(.inline)
        .task { _ = await pins.check(friend) }
    }

    private func keySection(_ title: LocalizedStringKey, _ key: String?) -> some View {
        Section(title) {
            HStack(alignment: .top) {
                Text(verbatim: key ?? "N/A")
                    .font(.caption.monospaced())
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if let key {
                    Button("general.copy", systemImage: "doc.on.doc") {
                        UIPasteboard.general.string = key
                        UINotificationFeedbackGenerator().notificationOccurred(.success)
                    }
                    .labelStyle(.iconOnly)
                    .buttonStyle(.borderless)
                }
            }
        }
    }

    private var safetyNumber: String? {
        guard let mine = identity.keys?.signingPublicKey, let theirs = friend.friendSigningKey.flatMap({ Data(base64Encoded: $0) }) else {
            #if DEBUG
            if LaunchOptions.friendsFixture { return "444 897 942 606" }
            #endif
            return nil
        }
        return SafetyNumber.derive(mine, theirs)
    }

    private func verify() {
        verifying = true
        Task {
            defer { verifying = false }
            try? await pins.markVerified(friend)
        }
    }
}
