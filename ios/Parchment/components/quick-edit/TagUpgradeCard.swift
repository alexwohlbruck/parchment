import ParchmentKit
import SwiftUI

/// `TagUpgradeCard.vue`: tags that are out of date, or a chain the place looks like, with the changes and what to do.
struct TagUpgradeCard: View {
    let upgrade: TagUpgrade
    let apply: () -> Void
    let decline: () -> Void
    let ignore: () -> Void

    var body: some View {
        Section {
            HStack(spacing: 10) {
                if let brand = upgrade.brand {
                    BrandLogo(url: brand.logoUrl.flatMap(URL.init(string:)), name: brand.name)
                } else {
                    Image(systemName: "sparkles").foregroundStyle(.orange).frame(width: 32)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: upgrade.brand.map { t("quickEdit.upgrade.brandTitle", ["brand": $0.name]) } ?? t("quickEdit.upgrade.title"))
                        .font(.subheadline.weight(.semibold))
                    Text(verbatim: t(upgrade.brand == nil ? "quickEdit.upgrade.hint" : "quickEdit.upgrade.brandHint"))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            ForEach(upgrade.changes, id: \.key) { TagChangeRow(change: $0) }
            HStack(spacing: 18) {
                Button("quickEdit.upgrade.apply", action: apply).fontWeight(.semibold)
                if let brand = upgrade.brand {
                    Button(t("quickEdit.upgrade.decline", ["brand": brand.name]), action: decline)
                }
                Button("quickEdit.upgrade.ignore", action: ignore).foregroundStyle(.secondary)
                Spacer(minLength: 0)
            }
            .buttonStyle(.borderless)
            .font(.subheadline)
        }
    }
}

/// `useTagUpgrades.ts`: the suggestion for the tags as they're edited, minus the ones ignored.
@MainActor @Observable
final class TagUpgradeCheck {
    private var latest: TagUpgrade?
    private var ignored: Set<String> = []

    var shown: TagUpgrade? { TagUpgrades.shown(latest, ignored: ignored) }

    /// Run from `.task(id: tags)`, which cancels the previous check as the tags change.
    func check(_ tags: [String: String]) async {
        guard !tags.isEmpty else { return latest = nil }
        try? await Task.sleep(for: .milliseconds(400))
        guard !Task.isCancelled, let next = try? await QuickEditService.shared.tagUpgrades(tags), !Task.isCancelled else { return }
        latest = next
    }

    func ignore() {
        if let latest { ignored.insert(TagUpgrades.signature(latest)) }
    }
}
