import SwiftUI

/// The reminder beside the account button (`RecoveryWordsHint.vue`): tap to view the words, hold for
/// "Remind me later".
struct RecoveryWordsHint: View {
    var size: CGFloat

    @State private var showingWords = false

    private let identity = IdentityStore.shared

    var body: some View {
        if identity.isReminderDue || showingWords {
            Menu {
                Button("settings.identity.recoveryKey.hint.later", systemImage: "clock") { identity.snoozeReminder() }
            } label: {
                Image(systemName: "key.fill")
                    .font(.system(size: size * 0.38, weight: .semibold))
                    .foregroundStyle(.tint)
                    .frame(width: size, height: size)
                    .background(.fill.tertiary, in: .capsule)
                    .overlay(alignment: .topTrailing) {
                        Circle().fill(.tint).frame(width: 8, height: 8).offset(x: -4, y: 4)
                    }
            } primaryAction: {
                showingWords = true
            }
            .accessibilityLabel(Text("settings.identity.recoveryKey.hint.title"))
            .sheet(isPresented: $showingWords) {
                RecoveryWordsSheet(mode: .view)
            }
        }
    }
}

/// What a passkey sign-in shows while its second tap unlocks the identity, and if that fails.
struct RestoreNoticeBanner: View {
    private let identity = IdentityStore.shared
    private let router = Router.shared

    var body: some View {
        Group {
            if let notice = identity.restoreNotice {
                HStack(spacing: 12) {
                    switch notice {
                    case .restoring:
                        ProgressView()
                        VStack(alignment: .leading, spacing: 2) {
                            Text("auth.passkey.restoringTitle").font(.subheadline.weight(.medium))
                            Text("auth.passkey.restoringDescription").font(.footnote).foregroundStyle(.secondary)
                        }
                    case .restored:
                        Label("auth.passkey.restoredSuccess", systemImage: "checkmark.circle.fill").font(.subheadline.weight(.medium))
                    case .failed:
                        Label("auth.passkey.restoreFailed", systemImage: "exclamationmark.triangle.fill").font(.subheadline.weight(.medium))
                        Button("notifications.manageIdentity") {
                            identity.restoreNotice = nil
                            router.push(.account())
                        }
                        .buttonStyle(.borderless)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .glassEffect(.regular, in: .rect(cornerRadius: 20))
                .padding(.horizontal, 16)
                .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .animation(.smooth, value: identity.restoreNotice)
        .task(id: identity.restoreNotice) {
            guard identity.restoreNotice == .restored || identity.restoreNotice == .failed else { return }
            try? await Task.sleep(for: .seconds(identity.restoreNotice == .failed ? 8 : 3))
            if !Task.isCancelled { identity.restoreNotice = nil }
        }
    }
}
