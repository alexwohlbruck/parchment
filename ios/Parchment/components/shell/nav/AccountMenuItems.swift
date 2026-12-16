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

/// `AccountDropdown.vue`'s sections: a due recovery words reminder first, then you, Settings, About and Sign out.
@MainActor
enum AccountMenuItems {
    static func sections(router: Router, onRecoveryWords: @escaping () -> Void, onFeedback: @escaping () -> Void,
                         onSignOut: @escaping () -> Void) -> [[AccountMenuItem]] {
        let auth = AuthStore.shared
        let identity = IdentityStore.shared
        var sections: [[AccountMenuItem]] = []
        if identity.isReminderDue {
            sections.append([
                AccountMenuItem(id: "words", title: t("settings.identity.recoveryKey.hint.title"), systemImage: "key.fill",
                                action: onRecoveryWords),
                AccountMenuItem(id: "later", title: t("settings.identity.recoveryKey.hint.later"), systemImage: "clock") {
                    identity.snoozeReminder()
                },
            ])
        }
        if let me = auth.me {
            sections.append([
                AccountMenuItem(id: "me", title: me.name, subtitle: me.email,
                                image: Avatar(image: auth.picture, initials: me.initials, size: 32).rendered()) {
                    router.push(.settings)
                },
            ])
        }
        var general = [AccountMenuItem(id: "settings", title: t("settings.title"), systemImage: "gear") { router.push(.settings) }]
        if IntegrationsStore.shared.isFeedbackActive {
            general.append(AccountMenuItem(id: "feedback", title: t("feedback.title"), systemImage: "exclamationmark.bubble",
                                           action: onFeedback))
        }
        sections.append(general)
        sections.append([
            AccountMenuItem(id: "about", title: t("about.title"), subtitle: "v\(AppInfo.version)", systemImage: "info.circle") {
                AboutStore.shared.isOpen = true
            },
        ])
        sections.append([
            AccountMenuItem(id: "signOut", title: t("palette.commands.signOut.name"), systemImage: "rectangle.portrait.and.arrow.right",
                            destructive: true, action: onSignOut),
        ])
        return sections
    }

    static func menuElements(_ sections: [[AccountMenuItem]]) -> [UIMenuElement] {
        sections.map { section in
            UIMenu(options: .displayInline, children: section.map { item in
                UIAction(title: item.title, subtitle: item.subtitle,
                         image: item.image ?? item.systemImage.flatMap { UIImage(systemName: $0) },
                         attributes: item.destructive ? .destructive : []) { _ in item.action() }
            })
        }
    }
}
