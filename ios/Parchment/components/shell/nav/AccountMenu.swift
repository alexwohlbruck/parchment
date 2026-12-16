import ParchmentKit
import SwiftUI

/// The account button and its menu, as `AccountDropdown.vue` on the web. A due recovery words reminder
/// (`RecoveryWordsHint.vue`) badges the button and leads the menu.
struct AccountMenu: View {
    var size: CGFloat = 40
    /// A toolbar takes its menu's label as an image at the image's own size, so the avatar is drawn to `size` first.
    var inToolbar = false

    @State private var confirmingSignOut = false
    @State private var showingWords = false
    @State private var showingFeedback = false

    private let auth = AuthStore.shared
    private let identity = IdentityStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        Menu {
            if identity.isReminderDue {
                Section {
                    Button("settings.identity.recoveryKey.hint.title", systemImage: "key.fill") { showingWords = true }
                    Button("settings.identity.recoveryKey.hint.later", systemImage: "clock") { identity.snoozeReminder() }
                }
            }
            if let me = auth.me {
                Section {
                    Button { router.push(.settings) } label: {
                        Text(verbatim: me.name)
                        Text(verbatim: me.email)
                        if let avatar = Avatar(image: auth.picture, initials: me.initials, size: 32).rendered() {
                            Image(uiImage: avatar)
                        }
                    }
                }
            }

            Button("settings.title", systemImage: "gear") { router.push(.settings) }
            if IntegrationsStore.shared.isFeedbackActive {
                Button("feedback.title", systemImage: "exclamationmark.bubble") { showingFeedback = true }
            }

            Section {
                Button { AboutStore.shared.isOpen = true } label: {
                    Text("about.title")
                    Text(verbatim: "v\(AppInfo.version)")
                    Image(systemName: "info.circle")
                }
            }

            Section {
                Button("palette.commands.signOut.name", systemImage: "rectangle.portrait.and.arrow.right", role: .destructive) {
                    confirmingSignOut = true
                }
            }
        } label: {
            avatar(size: size)
                .overlay(alignment: .topTrailing) {
                    if identity.isReminderDue { badge }
                }
        }
        .menuOrder(.fixed)
        // A Mac button-style menu hands its label to AppKit as an image at the photo's own size (a 256 px photo drew a
        // 280 pt square over the map); a plain button keeps SwiftUI drawing it at `size`.
        .buttonStyle(.plain)
        .accessibilityLabel(Text("settings.account.title"))
        .accessibilityValue(identity.isReminderDue ? Text("settings.identity.recoveryKey.hint.title") : Text(verbatim: ""))
        .signOutConfirmation(isPresented: $confirmingSignOut)
        .sheet(isPresented: $showingWords) { RecoveryWordsSheet(mode: .view) }
        .sheet(isPresented: $showingFeedback) { FeedbackSheet() }
    }

    /// Sits on the circle's edge at 45°, ringed in the sheet's background so it reads as a badge, not a stray dot.
    private var badge: some View {
        let diameter = max(10, size * 0.24)
        let inset = size / 2 * (1 - 1 / 2.squareRoot()) - diameter / 2
        return Circle()
            .fill(.red)
            .frame(width: diameter, height: diameter)
            .padding(2)
            .background(Color.knockout, in: .circle)
            .offset(x: -inset + 2, y: inset - 2)
    }

    @ViewBuilder
    private func avatar(size: CGFloat) -> some View {
        if let me = auth.me {
            let avatar = Avatar(image: auth.picture, initials: me.initials, size: size)
            if inToolbar, let image = avatar.rendered() { Image(uiImage: image) } else { avatar }
        } else {
            Image(systemName: "person.crop.circle.fill")
                .resizable()
                .symbolRenderingMode(.hierarchical)
                .foregroundStyle(.secondary)
                .frame(width: size, height: size)
        }
    }
}
