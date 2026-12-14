import ParchmentKit
import SwiftUI

/// `ReportForm.vue`: why it's wrong, a few optional words, then Send.
struct ReportSheet: View {
    let target: ReportTarget
    let title: String

    @Environment(\.dismiss) private var dismiss
    @State private var reason: ReportReason = .spam
    @State private var details = ""
    @State private var sending = false

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section("moderation.reportTitle") {
                    Picker("moderation.reportTitle", selection: $reason) {
                        ForEach(ReportReason.allCases, id: \.self) { reason in
                            Text(LocalizedStringKey(reason.labelKey)).tag(reason)
                        }
                    }
                    .pickerStyle(.inline)
                    .labelsHidden()
                }
                Section {
                    TextField("moderation.detailsLabel", text: $details, axis: .vertical)
                        .lineLimit(3...6)
                        .onChange(of: details) { _, value in details = String(value.prefix(500)) }
                }
            }
            .navigationTitle(Text(verbatim: title))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("general.cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("moderation.send", action: send).disabled(sending)
                }
            }
        }
    }

    private func send() {
        sending = true
        Task {
            defer { sending = false }
            do {
                try await ModerationService().report(target, reason: reason, details: details)
                BannerStore.shared.show(String(localized: "moderation.sent"))
                dismiss()
            } catch {
                BannerStore.shared.error(String(localized: "moderation.sendFailed"))
            }
        }
    }
}
