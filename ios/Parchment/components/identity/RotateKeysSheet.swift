import ParchmentKit
import SwiftUI

/// `RotateKeysDialog.vue`: what rotating means, the progress while it runs (the sheet stays put and the screen awake),
/// the new words, then the outcome with any passkey that couldn't be re-secured.
struct RotateKeysSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var banner: BannerMessage?

    private let rotation = KeyRotationStore.shared

    var body: some View {
        NavigationStack {
            content
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    if !rotation.isRunning {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("friends.cancel", systemImage: "xmark") { dismiss() }
                        }
                    }
                }
        }
        .sheetDetents([.large])
        .interactiveDismissDisabled(rotation.isRunning)
        .transientBanner($banner)
    }

    @ViewBuilder
    private var content: some View {
        switch rotation.step {
        case .before: before
        case .running(let phase): running(phase)
        case .words(let words): RotationWordsStep(words: words, banner: $banner)
        case .done(let failures): done(failures)
        case .failed(let message): failed(message)
        }
    }

    private var before: some View {
        StepLayout {
            StepTitle(title: "friends.rotateKeys.title", description: "friends.rotateKeys.description")
            Text("friends.rotateKeys.subDescription").foregroundStyle(.secondary)
            VStack(alignment: .leading, spacing: 12) {
                Text("friends.rotateKeys.beforeYouContinue").font(.headline)
                point("friends.rotateKeys.warning.newWords", "text.word.spacing")
                point("friends.rotateKeys.warning.tapEach", "person.badge.key")
                point("friends.rotateKeys.warning.keepOpen", "iphone")
                point("friends.rotateKeys.warning.failsSafe", "checkmark.shield")
            }
        } actions: {
            PrimaryButton(title: "friends.rotateKeys.action") { rotation.start() }
        }
    }

    private func point(_ text: LocalizedStringKey, _ symbol: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Image(systemName: symbol)
                .foregroundStyle(Theme.primary)
                .frame(width: 24)
            Text(text).font(.subheadline)
        }
    }

    private func running(_ phase: String) -> some View {
        StepLayout {
            StepTitle(title: "friends.rotateKeys.runningTitle", description: "friends.rotateKeys.runningDescription")
            HStack(spacing: 12) {
                ProgressView()
                Text(verbatim: phase).font(.subheadline).foregroundStyle(.secondary)
                    .contentTransition(.opacity)
            }
            .animation(.smooth, value: phase)
        } actions: {
            EmptyView()
        }
    }

    private func done(_ failures: [KeyRotationStore.SlotFailure]) -> some View {
        StepLayout {
            StepTitle(title: "friends.rotateKeys.doneTitle", description: "friends.rotateKeys.doneDescription")
            if !failures.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Label("friends.rotateKeys.notResecuredTitle", systemImage: "exclamationmark.triangle.fill")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.orange)
                    ForEach(failures) { failure in
                        Text(verbatim: t("friends.rotateKeys.slotWarning", ["id": String(failure.credentialId.prefix(8)), "reason": failure.reason]))
                            .font(.footnote)
                    }
                }
            }
        } actions: {
            PrimaryButton(title: "friends.rotateKeys.close") { dismiss() }
        }
    }

    private func failed(_ message: String) -> some View {
        StepLayout {
            Label("friends.rotateKeys.failedTitle", systemImage: "xmark.octagon.fill")
                .font(.title2.bold())
                .foregroundStyle(.red)
            Text(verbatim: message).foregroundStyle(.secondary)
        } actions: {
            PrimaryButton(title: "friends.rotateKeys.close") { dismiss() }
        }
    }
}

/// The new words with the optional check (13's setup words). Continue commits; backing out cancels the rotation.
private struct RotationWordsStep: View {
    let words: [String]
    @Binding var banner: BannerMessage?

    @State private var checking = false
    @State private var passed = false

    private let rotation = KeyRotationStore.shared

    var body: some View {
        StepLayout {
            StepTitle(title: "friends.rotateKeys.recoveryWordsTitle", description: "friends.rotateKeys.recoveryWordsDescription")
            if checking {
                RecoveryWordCheck(words: words, passed: $passed)
                Button("settings.identity.recoveryKey.check.showAgain") { checking = false; passed = false }
                    .buttonStyle(.borderless)
            } else {
                RecoveryWordGrid(words: words) {
                    banner = BannerMessage(text: String(localized: "settings.identity.recoveryKey.setup.keyCopiedToast"))
                }
                Button("settings.identity.recoveryKey.check.start") { checking = true }
                    .buttonStyle(.borderless)
            }
        } actions: {
            PrimaryButton(title: "general.continue") { rotation.answerWords(checked: checking && passed) }
                .disabled(checking && !passed)
            Button("friends.cancel", role: .cancel) { rotation.answerWords(checked: nil) }
                .buttonStyle(.borderless)
        }
        .privacySensitive()
    }
}
