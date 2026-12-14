import ParchmentKit
import SwiftUI

/// `ContentActions.vue`: Report, and Block when the content has an author, in an item's ⋯ menu.
struct ContentActionsMenu: View {
    let target: ReportTarget
    /// "Report review", "Report note" and so on.
    let reportTitle: String

    @State private var reporting = false
    @State private var confirmingBlock = false

    private let auth = AuthStore.shared
    private let blocks = BlocksStore.shared

    private var authorName: String { target.authorName ?? target.authorKey ?? "" }

    var body: some View {
        if auth.isSignedIn {
            Menu {
                ContentActionsMenuItems(target: target, reportTitle: reportTitle,
                                        report: { reporting = true }, block: { confirmingBlock = true })
            } label: {
                Image(systemName: "ellipsis")
                    .frame(width: 28, height: 28)
                    .contentShape(.rect)
            }
            .accessibilityLabel(Text("moderation.report"))
            .foregroundStyle(.secondary)
            .sheet(isPresented: $reporting) { ReportSheet(target: target, title: reportTitle) }
            .blockConfirmation(isPresented: $confirmingBlock, target: target)
        }
    }
}

/// The menu's rows, for views that already have a menu to add them to.
struct ContentActionsMenuItems: View {
    let target: ReportTarget
    let reportTitle: String
    let report: () -> Void
    let block: () -> Void

    var body: some View {
        Button(action: report) { Label { Text(verbatim: reportTitle) } icon: { Image(systemName: "flag") } }
        if target.authorKey != nil {
            Button(role: .destructive, action: block) {
                Label { Text(verbatim: t("moderation.block", ["name": target.authorName ?? target.authorKey ?? ""])) }
                    icon: { Image(systemName: "hand.raised") }
            }
        }
    }
}

extension View {
    /// The one confirmation before blocking someone.
    func blockConfirmation(isPresented: Binding<Bool>, target: ReportTarget) -> some View {
        let name = target.authorName ?? target.authorKey ?? ""
        return alert(Text(verbatim: t("moderation.blockTitle", ["name": name])), isPresented: isPresented) {
            Button("general.cancel", role: .cancel) {}
            Button("moderation.blockAction", role: .destructive) {
                guard let key = target.authorKey else { return }
                Task {
                    do {
                        try await BlocksStore.shared.block(authorKey: key, label: name)
                        BannerStore.shared.show(t("moderation.blocked", ["name": name]))
                    } catch {
                        BannerStore.shared.error(t("moderation.blockFailed", ["name": name]))
                    }
                }
            }
        } message: {
            Text("moderation.blockDescription")
        }
    }
}
