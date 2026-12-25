import ParchmentKit
import SwiftUI

/// `ReportList.vue`: reports waiting for a moderator, resolved or dismissed in place.
struct ReportsPage: View {
    @State private var status = "open"
    @State private var reports: [ContentReport] = []
    @State private var loading = false

    private let service = ModerationService()

    var body: some View {
        GroupedList {
            Picker("settings.reports.title", selection: $status) {
                ForEach(["open", "resolved", "dismissed"], id: \.self) { Text(verbatim: t("settings.reports.status.\($0)")).tag($0) }
            }
            .pickerStyle(.segmented)
            .listRowBackground(Color.clear)
            if loading {
                ProgressView().frame(maxWidth: .infinity)
            } else if reports.isEmpty {
                Text("settings.reports.empty").foregroundStyle(.secondary)
            }
            ForEach(reports) { report in
                VStack(alignment: .leading, spacing: 6) {
                    HStack(alignment: .firstTextBaseline) {
                        Text(verbatim: "\(t(report.typeKey)) · \(t(report.reasonKey))").font(.subheadline.weight(.semibold))
                        Spacer()
                        if let date = ISODate.parse(report.createdAt) {
                            Text(date, format: .dateTime.month(.abbreviated).day().year().hour().minute())
                                .font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    if let text = report.context.text { Text(verbatim: text).font(.callout) }
                    if let details = report.details { Text(verbatim: details).font(.footnote).foregroundStyle(.secondary) }
                    Text(verbatim: meta(report)).font(.caption).foregroundStyle(.secondary)
                }
                .swipeActions {
                    if report.status == "open" {
                        Button("settings.reports.resolve") { update(report, "resolved") }.tint(.green)
                        Button("settings.reports.dismiss") { update(report, "dismissed") }
                    } else {
                        Button("settings.reports.reopen") { update(report, "open") }
                    }
                }
            }
        }
        .navigationTitle("settings.reports.title")
        .task(id: status) { await load() }
    }

    private func meta(_ report: ContentReport) -> String {
        let author = (report.context.authorName ?? report.authorKey).map { t("settings.reports.author", ["author": $0]) }
        let reporter = report.reporterEmail.map { t("settings.reports.reportedBy", ["email": $0]) } ?? t("settings.reports.deletedReporter")
        return [author, report.context.placeName, reporter].compactMap(\.self).joined(separator: " · ")
    }

    private func load() async {
        loading = true
        defer { loading = false }
        reports = (try? await service.reports(status: status)) ?? []
    }

    private func update(_ report: ContentReport, _ next: String) {
        Task {
            do {
                try await service.setStatus(report.id, next)
                reports.removeAll { $0.id == report.id }
            } catch {
                BannerStore.shared.error(t("settings.reports.updateFailed"))
            }
        }
    }
}
