import ParchmentKit
import SwiftUI

/// `QuickEditForm.vue`: the preset's fields in sections (Details open, the rest collapsed with what they hold), every
/// tag, a change note and the button. Sections only; the caller's list
/// holds them and runs `upgrades.check` as the tags change.
struct QuickEditForm: View {
    let preset: EditablePreset?
    let tags: [String: String]
    let point: Coordinates?
    let upgrades: TagUpgradeCheck
    let sandbox: String?
    let submitTitle: LocalizedStringKey
    let submitting: Bool
    let set: TagWriter
    var brandApplied: (NsiBrand) -> Void = { _ in }
    let submit: (String) -> Void

    @State private var comment = ""
    @State private var open: Set<String> = Self.launchOpen

    /// Sections a screenshot launch opens (`expand`: `features`, `contact`, `all`, …).
    private static var launchOpen: Set<String> {
        #if DEBUG
        Set((LaunchOptions.expand ?? "").split(separator: ",").map(String.init))
        #else
        []
        #endif
    }

    private static let symbols: [FieldGroups.SectionId: String] = [
        .features: "checklist", .hours: "clock", .address: "mappin.and.ellipse", .contact: "phone", .more: "ellipsis.circle",
    ]

    var body: some View {
        let sections = FieldGroups.group(preset?.fields ?? [], tags: tags)
        if let shown = upgrades.shown {
            TagUpgradeCard(upgrade: shown, apply: { apply(shown) }, decline: { decline(shown) }, ignore: upgrades.ignore)
        }
        if let basics = sections.first(where: { $0.id == .basics }) {
            Section {
                ForEach(basics.fields, id: \.id) { TagField(field: $0, tags: tags, set: set) }
            }
        }
        Section {
            ForEach(sections.filter { $0.id != .basics }, id: \.id) { section in
                DisclosureGroup(isExpanded: expanded(section.id.rawValue)) {
                    if section.id == .features {
                        FeatureChips(fields: section.fields, tags: tags, set: set)
                    } else {
                        ForEach(section.fields, id: \.id) { TagField(field: $0, tags: tags, point: point, set: set) }
                    }
                } label: {
                    SectionLabel(title: t(section.id.titleKey), symbol: Self.symbols[section.id] ?? "list.bullet",
                                 preview: open.contains(section.id.rawValue) ? nil : FieldGroups.preview(section, tags: tags).nilIfEmpty,
                                 filled: section.filled)
                }
            }
            DisclosureGroup(isExpanded: expanded("all")) {
                RawTagEditor(tags: tags, set: set)
            } label: {
                SectionLabel(title: t("quickEdit.allTags"), symbol: "tag", preview: nil, filled: tags.count)
            }
        }
        QuickEditSubmit(comment: $comment, sandbox: sandbox, title: submitTitle, symbol: "paperplane", submitting: submitting,
                        enabled: !tags.isEmpty) { submit(comment) }
    }

    private func apply(_ upgrade: TagUpgrade) {
        for change in upgrade.changes { set(change.key, change.to) }
        if let brand = upgrade.brand { brandApplied(brand) }
    }

    private func decline(_ upgrade: TagUpgrade) {
        guard let wikidata = upgrade.brand?.wikidata else { return }
        set("not:brand:wikidata", TagUpgrades.declining(wikidata, tags: tags))
    }

    private func expanded(_ id: String) -> Binding<Bool> {
        Binding(get: { open.contains(id) }, set: { if $0 { open.insert(id) } else { open.remove(id) } })
    }
}

/// `FormSection.vue`'s trigger: icon, title, and while closed, what's inside or how many.
struct SectionLabel: View {
    let title: String
    let symbol: String
    let preview: String?
    let filled: Int

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: symbol).foregroundStyle(.secondary).frame(width: 22)
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: title).foregroundStyle(.primary)
                if let preview { Text(verbatim: preview).font(.footnote).foregroundStyle(.secondary).lineLimit(1) }
            }
            Spacer(minLength: 4)
            if preview == nil, filled > 0 { Text(verbatim: "\(filled)").font(.callout.monospacedDigit()).foregroundStyle(.secondary) }
        }
    }
}

/// The change note, the sandbox notice, and the one button that sends the edit.
struct QuickEditSubmit: View {
    @Binding var comment: String
    let sandbox: String?
    let title: LocalizedStringKey
    let symbol: String
    let submitting: Bool
    let enabled: Bool
    let submit: () -> Void

    var body: some View {
        Section {
            TextField("quickEdit.commentPlaceholder", text: $comment, axis: .vertical).lineLimit(1...3)
        } footer: {
            if let sandbox {
                Label(t("quickEdit.sandboxNotice", ["server": sandbox]), systemImage: "flask")
            }
        }
        Section {
            Button(action: submit) {
                Group {
                    if submitting { ProgressView() } else { Label(title, systemImage: symbol) }
                }
                .frame(maxWidth: .infinity)
            }
            .actionButton(.primary)
            .controlSize(.large)
            .disabled(!enabled || submitting)
            .listRowBackground(Color.clear)
            .listRowInsets(EdgeInsets())
        }
    }
}
