import ParchmentKit
import SwiftUI

/// `RawTagEditor.vue`: every tag as `key = value`, each part edited in place and committed on Return, with remove, and
/// a blank row to add one.
struct RawTagEditor: View {
    let tags: [String: String]
    let set: TagWriter

    @State private var newKey = ""
    @State private var newValue = ""

    var body: some View {
        ForEach(tags.keys.sorted(), id: \.self) { key in
            RawTagRow(key: key, value: tags[key] ?? "", set: set)
        }
        HStack(spacing: 6) {
            TextField("quickEdit.rawKey", text: $newKey).rawTagStyle()
            Text(verbatim: "=").foregroundStyle(.secondary)
            TextField("quickEdit.rawValue", text: $newValue).rawTagStyle().onSubmit(add)
            Button("general.add", systemImage: "plus.circle.fill", action: add)
                .labelStyle(.iconOnly)
                .disabled(newKey.trimmingCharacters(in: .whitespaces).isEmpty)
        }
        .buttonStyle(.borderless)
    }

    private func add() {
        let key = newKey.trimmingCharacters(in: .whitespaces)
        guard !key.isEmpty else { return }
        set(key, newValue.trimmingCharacters(in: .whitespaces))
        newKey = ""
        newValue = ""
    }
}

private struct RawTagRow: View {
    let key: String
    let value: String
    let set: TagWriter

    @State private var keyText = ""
    @State private var valueText = ""

    var body: some View {
        HStack(spacing: 6) {
            TextField("quickEdit.rawKey", text: $keyText).rawTagStyle().onSubmit(rename)
            Text(verbatim: "=").foregroundStyle(.secondary)
            TextField("quickEdit.rawValue", text: $valueText).rawTagStyle().onSubmit { set(key, valueText) }
            Button("general.remove", systemImage: "minus.circle.fill", role: .destructive) { set(key, nil) }
                .labelStyle(.iconOnly)
                .foregroundStyle(.red)
        }
        .buttonStyle(.borderless)
        .onAppear { keyText = key; valueText = value }
        .onChange(of: value) { _, next in valueText = next }
    }

    private func rename() {
        let next = keyText.trimmingCharacters(in: .whitespaces)
        guard !next.isEmpty, next != key else { return keyText = key }
        set(key, nil)
        set(next, valueText)
    }
}

private extension View {
    func rawTagStyle() -> some View {
        font(.callout.monospaced())
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .submitLabel(.done)
    }
}

/// `DuplicateList.vue`: places like this one already nearby, each with a way to edit it instead.
struct DuplicateList: View {
    let candidates: [DuplicateCandidate]
    let edit: (DuplicateCandidate) -> Void

    var body: some View {
        Section {
            ForEach(candidates, id: \.osm) { candidate in
                HStack {
                    Text(verbatim: "\(candidate.name ?? candidate.placeType ?? candidate.osm) · \(Int(candidate.distanceM.rounded())) m")
                        .lineLimit(1)
                    Spacer(minLength: 8)
                    Button("quickEdit.editThisInstead", systemImage: "pencil") { edit(candidate) }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                }
            }
        } header: {
            Label("quickEdit.duplicatesTitle", systemImage: "exclamationmark.triangle.fill")
                .foregroundStyle(.orange)
        } footer: {
            Text("quickEdit.duplicatesHint")
        }
    }
}

/// `ClosedForm.vue`: what closing the business changes, a change note, and the button.
struct ClosedForm: View {
    let name: String
    let tags: [String: String]
    let closedTags: [String: String]
    let sandbox: String?
    let submitting: Bool
    let replaced: () -> Void
    let submit: (String) -> Void

    @State private var comment = ""

    var body: some View {
        let diff = TagEdits.diff(tags, closedTags)
        Section {
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: t("quickEdit.closed.title", ["name": name])).font(.headline)
                Text("quickEdit.closed.description").font(.subheadline).foregroundStyle(.secondary)
            }
            .padding(.vertical, 2)
            Button("quickEdit.closed.replaced", action: replaced)
        }
        Section {
            DisclosureGroup {
                ForEach(diff, id: \.key) { change in TagChangeRow(change: change) }
            } label: {
                SectionLabel(title: t("quickEdit.closed.tagChanges"), symbol: "tag", preview: nil, filled: diff.count)
            }
        }
        QuickEditSubmit(comment: $comment, sandbox: sandbox, title: "quickEdit.closed.submit", symbol: "door.left.hand.closed",
                        submitting: submitting, enabled: true) { submit(comment) }
    }
}

/// `TagDiff.vue`'s row: removed values struck through, then what replaces them.
struct TagChangeRow: View {
    let change: TagChange

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 4) {
            Text(verbatim: "\(change.key):").foregroundStyle(.secondary)
            if let from = change.from { Text(verbatim: from).strikethrough().foregroundStyle(change.to == nil ? .red : .secondary) }
            if change.from != nil, change.to != nil { Image(systemName: "arrow.right").font(.caption2).foregroundStyle(.tertiary) }
            if let to = change.to { Text(verbatim: to).foregroundStyle(.green) }
        }
        .font(.footnote.monospaced())
        .lineLimit(2)
    }
}
