import ParchmentKit
import SwiftUI
import UniformTypeIdentifiers

/// The 24 words in a numbered two-column grid, in a dashed card that copies them when tapped.
struct RecoveryWordGrid: View {
    let words: [String]
    var onCopy: () -> Void = {}

    @State private var copied = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("settings.identity.recoveryKey.view.keyLabel")
                .font(.footnote)
                .foregroundStyle(.secondary)
            Button(action: copy) {
                VStack(spacing: 12) {
                    Grid(alignment: .leading, horizontalSpacing: 24, verticalSpacing: 6) {
                        ForEach(0..<(words.count + 1) / 2, id: \.self) { row in
                            GridRow {
                                cell(row * 2)
                                cell(row * 2 + 1)
                            }
                        }
                    }
                    Label(copied ? "settings.identity.recoveryKey.view.copied" : "settings.identity.recoveryKey.view.copyToClipboard",
                          systemImage: copied ? "checkmark" : "doc.on.doc")
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(copied ? Color.green : Color.accentColor)
                }
                .frame(maxWidth: .infinity)
                .padding(16)
                .background {
                    RoundedRectangle(cornerRadius: 12)
                        .strokeBorder(style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
                        .foregroundStyle(.tertiary)
                }
            }
            .buttonStyle(.plain)
            .privacySensitive()
            .sensoryFeedback(.success, trigger: copied) { _, new in new }
        }
    }

    @ViewBuilder
    private func cell(_ index: Int) -> some View {
        if index < words.count {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(verbatim: "\(index + 1)")
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(.secondary)
                    .frame(width: 18, alignment: .trailing)
                Text(verbatim: words[index])
                    .font(.body.monospaced())
            }
        }
    }

    /// Kept to this device: the words never ride Universal Clipboard to another one.
    private func copy() {
        UIPasteboard.general.setItems([[UTType.plainText.identifier: words.joined(separator: " ")]], options: [.localOnly: true])
        copied = true
        onCopy()
    }
}

/// "Check my copy": asks for one random word, compared trimmed and in lowercase.
struct RecoveryWordCheck: View {
    let words: [String]
    @Binding var passed: Bool

    @State private var position = Int.random(in: 0..<RecoveryWords.count)
    @State private var typed = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("settings.identity.recoveryKey.check.prompt")
                .font(.subheadline)
                .foregroundStyle(.secondary)
            HStack(spacing: 4) {
                Text(verbatim: t("settings.identity.recoveryKey.check.wordLabel", ["number": position + 1]))
                if passed { Image(systemName: "checkmark").foregroundStyle(.green) }
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
            TextField("", text: $typed)
                .font(.body.monospaced())
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .privacySensitive()
                .padding(12)
                .background(.fill.tertiary, in: .rect(cornerRadius: 10))
        }
        .onChange(of: typed) { _, text in
            passed = position < words.count && RecoveryWords.same(typed: text, word: words[position])
        }
    }
}
