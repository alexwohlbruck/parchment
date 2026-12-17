import ParchmentKit
import SwiftUI

/// The account button and its menu, as `AccountDropdown.vue` on the web. A due recovery words reminder
/// (`RecoveryWordsHint.vue`) badges the button and leads the menu.
struct AccountMenu: View {
    var size: CGFloat = 40

    @State private var confirmingSignOut = false
    @State private var showingWords = false
    @State private var showingFeedback = false
    @State private var showingHotkeys = false
    @State private var browser: BrowserPage?

    private let auth = AuthStore.shared
    private let identity = IdentityStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        Menu {
            let sections = AccountMenuItems.sections(router: router, actions: AccountMenuActions(
                recoveryWords: { showingWords = true }, feedback: { showingFeedback = true }, shortcuts: { showingHotkeys = true },
                open: { browser = BrowserPage(url: $0) }, signOut: { confirmingSignOut = true }))
            ForEach(sections) { section in
                if let title = section.title {
                    Section(title) { rows(section.items) }
                } else {
                    Section { rows(section.items) }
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
        .sheet(isPresented: $showingHotkeys) { HotkeysSheet() }
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
        .task { await AccountMenuItems.refresh() }
    }

    private func rows(_ items: [AccountMenuItem]) -> some View {
        ForEach(items) { item in
            Button(role: item.destructive ? .destructive : nil, action: item.action) {
                Text(verbatim: item.title)
                if let subtitle = item.subtitle { Text(verbatim: subtitle) }
                if let image = item.image {
                    Image(uiImage: image)
                } else if let systemImage = item.systemImage {
                    Image(systemName: systemImage)
                }
            }
        }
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
            Avatar(image: auth.picture, initials: me.initials, size: size)
        } else {
            Image(systemName: "person.crop.circle.fill")
                .resizable()
                .symbolRenderingMode(.hierarchical)
                .foregroundStyle(.secondary)
                .frame(width: size, height: size)
        }
    }
}
