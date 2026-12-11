import ParchmentKit
import SwiftUI

/// `ImportStyleDialog.vue`: paste a style, pick one of its layers.
struct LayerStyleImportSheet: View {
    let onSelect: (StyleImport.Candidate) -> Void

    @State private var text = ""
    @State private var parsed: StyleImport.Parsed?
    @State private var errorKey: String?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                if let parsed {
                    Section {
                        ForEach(parsed.candidates) { candidate in
                            Button {
                                onSelect(candidate)
                                dismiss()
                            } label: {
                                row(candidate)
                            }
                            .disabled(!candidate.importable)
                        }
                    } header: {
                        Text(verbatim: parsed.name ?? String(localized: "layers.editor.import.untitledStyle"))
                    } footer: {
                        Text(verbatim: t("layers.editor.import.count", ["n": "\(parsed.candidates.filter(\.importable).count)",
                                                                       "total": "\(parsed.candidates.count)"]))
                    }
                    Section {
                        Button("layers.editor.import.back", systemImage: "arrow.uturn.backward") { self.parsed = nil }
                    }
                } else {
                    Section {
                        TextField("layers.editor.import.placeholder", text: $text, axis: .vertical)
                            .font(.footnote.monospaced())
                            .lineLimit(8...16)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                        if let errorKey {
                            Text(LocalizedStringKey("layers.editor.import.errors.\(errorKey)")).font(.footnote).foregroundStyle(.red)
                        }
                    } footer: {
                        Text("layers.editor.import.description")
                    }
                    Section {
                        Button("layers.editor.import.parse", action: parse)
                            .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
            .navigationTitle(Text("layers.editor.import.title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(role: .close) { dismiss() } } }
        }
        .presentationDetents([.large])
    }

    private func row(_ candidate: StyleImport.Candidate) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text(verbatim: candidate.name).foregroundStyle(.primary).lineLimit(1)
                Spacer()
                Text(verbatim: candidate.kind).font(.caption.monospaced()).foregroundStyle(.secondary)
            }
            ForEach(candidate.warnings, id: \.self) { warning in
                Label(LocalizedStringKey("layers.editor.import.warnings.\(warning)"), systemImage: "exclamationmark.triangle")
                    .font(.caption)
                    .foregroundStyle(.orange)
            }
        }
    }

    private func parse() {
        do {
            parsed = try StyleImport.parse(text)
            errorKey = nil
        } catch let error as StyleImport.ParseError {
            errorKey = error.key
        } catch {
            errorKey = "invalidJson"
        }
    }
}
