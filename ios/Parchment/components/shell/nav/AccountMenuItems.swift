import ParchmentKit
import UIKit

/// One row of the account menu, drawn by SwiftUI's `Menu` on iPhone and iPad and by the Mac toolbar's `UIMenu`.
struct AccountMenuItem: Identifiable {
    let id: String
    let title: String
    var subtitle: String?
    var systemImage: String?
    var image: UIImage?
    var destructive = false
    let action: () -> Void
}

struct AccountMenuSection: Identifiable {
    let id: String
    var title: String?
    let items: [AccountMenuItem]
}

/// What the account menu asks its host to present.
struct AccountMenuActions {
    let recoveryWords: () -> Void
    let feedback: () -> Void
    let shortcuts: () -> Void
    let open: (URL) -> Void
    let signOut: () -> Void
}

/// `AccountDropdown.vue`'s sections: a due recovery words reminder first, then you, the help links, Settings, About,
/// What's new and Sign out.
@MainActor
enum AccountMenuItems {
    static func sections(router: Router, actions: AccountMenuActions) -> [AccountMenuSection] {
        let auth = AuthStore.shared
        let identity = IdentityStore.shared
        let osm = OsmAccountService.shared
        let about = AboutStore.shared
        var sections: [AccountMenuSection] = []
        if identity.isReminderDue {
            sections.append(AccountMenuSection(id: "reminder", items: [
                AccountMenuItem(id: "words", title: t("settings.identity.recoveryKey.hint.title"), systemImage: "key.fill",
                                action: actions.recoveryWords),
                AccountMenuItem(id: "later", title: t("settings.identity.recoveryKey.hint.later"), systemImage: "clock") {
                    identity.snoozeReminder()
                },
            ]))
        }
        if let me = auth.me {
            var you = [AccountMenuItem(id: "me", title: me.name, subtitle: me.email,
                                       image: Avatar(image: auth.picture, initials: me.initials, size: 32).rendered()) {
                router.push(.settings)
            }]
            if let count = osm.changesetCount, let profile = osm.profileURL {
                you.append(AccountMenuItem(id: "osm", title: t("profileMenu.osmContributions", ["count": count.formatted()]),
                                           systemImage: "map") { actions.open(profile) })
            }
            sections.append(AccountMenuSection(id: "you", items: you))
        }
        var help: [AccountMenuItem] = []
        if CommandStore.shared.hasKeyboard {
            help.append(AccountMenuItem(id: "shortcuts", title: t("profileMenu.shortcuts"), systemImage: "keyboard",
                                        action: actions.shortcuts))
        }
        help.append(AccountMenuItem(id: "docs", title: t("profileMenu.docs"), systemImage: "doc.text") { actions.open(AboutStore.docsURL) })
        help.append(AccountMenuItem(id: "apiDocs", title: t("profileMenu.apiDocs"), systemImage: "chevron.left.forwardslash.chevron.right") {
            actions.open(AboutStore.apiDocsURL)
        })
        sections.append(AccountMenuSection(id: "help", items: help))
        var general = [AccountMenuItem(id: "settings", title: t("settings.title"), systemImage: "gear") { router.push(.settings) }]
        if IntegrationsStore.shared.isFeedbackActive {
            general.append(AccountMenuItem(id: "feedback", title: t("feedback.title"), systemImage: "exclamationmark.bubble",
                                           action: actions.feedback))
        }
        sections.append(AccountMenuSection(id: "general", items: general))
        sections.append(AccountMenuSection(id: "about", items: [
            AccountMenuItem(id: "about", title: t("about.title"), subtitle: "v\(AppInfo.version)", systemImage: "info.circle") {
                about.isOpen = true
            },
        ]))
        sections.append(AccountMenuSection(id: "whatsNew", title: t("profileMenu.whatsNew"), items: [
            AccountMenuItem(id: "release", title: about.latestRelease?.title ?? t("profileMenu.fullChangelog"), systemImage: "calendar") {
                actions.open(about.latestRelease?.url ?? GitHubReleasesService.releasesURL)
            },
        ]))
        sections.append(AccountMenuSection(id: "signOut", items: [
            AccountMenuItem(id: "signOut", title: t("palette.commands.signOut.name"), systemImage: "rectangle.portrait.and.arrow.right",
                            destructive: true, action: actions.signOut),
        ]))
        return sections
    }

    /// The release title and OpenStreetMap count the menu shows, refreshed as it opens.
    static func refresh() async {
        await AboutStore.shared.loadLatestRelease()
        await OsmAccountService.shared.refreshProfile()
    }

    static func menuElements(_ sections: [AccountMenuSection]) -> [UIMenuElement] {
        sections.map { section in
            UIMenu(title: section.title ?? "", options: .displayInline, children: section.items.map { item in
                UIAction(title: item.title, subtitle: item.subtitle,
                         image: item.image ?? item.systemImage.flatMap { UIImage(systemName: $0) },
                         attributes: item.destructive ? .destructive : []) { _ in item.action() }
            })
        }
    }
}
