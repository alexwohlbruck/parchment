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
    private let about = AboutStore.shared
    private let osm = OsmAccountService.shared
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
                    if let count = osm.changesetCount, let profile = osm.profileURL {
                        Button { browser = BrowserPage(url: profile) } label: {
                            Text(verbatim: t("profileMenu.osmContributions", ["count": count.formatted()]))
                            Image(systemName: "map")
                        }
                    }
                }
            }

            Section {
                if CommandStore.shared.hasKeyboard {
                    Button("profileMenu.shortcuts", systemImage: "keyboard") { showingHotkeys = true }
                }
                Button("profileMenu.docs", systemImage: "doc.text") { browser = BrowserPage(url: AboutStore.docsURL) }
                Button("profileMenu.apiDocs", systemImage: "chevron.left.forwardslash.chevron.right") {
                    browser = BrowserPage(url: AboutStore.apiDocsURL)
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

            Section("profileMenu.whatsNew") {
                Button {
                    browser = BrowserPage(url: about.latestRelease?.url ?? GitHubReleasesService.releasesURL)
                } label: {
                    if let release = about.latestRelease { Text(verbatim: release.title) } else { Text("profileMenu.fullChangelog") }
                    Image(systemName: "calendar")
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
        .sheet(isPresented: $showingHotkeys) { HotkeysSheet() }
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
        .task {
            await about.loadLatestRelease()
            await osm.refreshProfile()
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
