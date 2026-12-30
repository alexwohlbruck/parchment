import SwiftUI
import ParchmentKit

/// `AskComposer.vue` as Messages' field: a glass capsule with the text and a send button that turns into Stop.
struct AskComposer: View {
    @Binding var text: String
    let placeholder: LocalizedStringKey
    let isRunning: Bool
    var focused: FocusState<Bool>.Binding
    let send: () -> Void
    let stop: () -> Void

    @Environment(\.isInPagePane) private var inPane

    private static let limit = 500

    private var trimmed: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        HStack(alignment: .bottom, spacing: 8) {
            TextField(placeholder, text: $text, axis: .vertical)
                .lineLimit(1...5)
                .submitLabel(.send)
                .focused(focused)
                .onSubmit(submit)
                .onChange(of: text) { _, value in
                    if value.count > Self.limit { text = String(value.prefix(Self.limit)) }
                }
                .padding(.vertical, 11)
                .padding(.leading, 16)
            Button(action: isRunning ? stop : submit) {
                Image(systemName: isRunning ? "stop.circle.fill" : "arrow.up.circle.fill")
                    .scaledFont(30, relativeTo: .largeTitle)
                    .foregroundStyle(isRunning || !trimmed.isEmpty ? Theme.primary : Color.secondary)
            }
            .buttonStyle(.plain)
            .disabled(!isRunning && trimmed.isEmpty)
            .accessibilityLabel(Text(isRunning ? "general.cancel" : "ask.title"))
            .padding(.trailing, 7)
            .padding(.bottom, 7)
        }
        .frame(minHeight: 44)
        .controlGlass(in: .rect(cornerRadius: inPane ? MacSidebarMetrics.footRadius : 22, style: .continuous))
        .padding(.horizontal, inPane ? MacSidebarMetrics.footInset : 16)
        .padding(.bottom, inPane ? MacSidebarMetrics.footInset : 8)
    }

    private func submit() {
        guard !isRunning, !trimmed.isEmpty else { return }
        send()
    }
}
