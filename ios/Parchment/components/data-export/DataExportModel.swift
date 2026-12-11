import Foundation
import ParchmentKit

/// The web's `useDataExport` and `DataExportSection.vue` state: which modules to include, how many private records
/// each holds, and the file the export becomes.
@Observable
@MainActor
final class DataExportModel {
    typealias Module = ExportFormat.Module

    struct ExportedFile: Identifiable, Equatable {
        let url: URL
        var id: String { url.absoluteString }
    }

    var selected = Set(Module.allCases)
    private(set) var exporting = false
    private(set) var privateCounts: [Module: Int] = [:]
    var file: ExportedFile?

    private let service: DataExportService
    private let identity: IdentityStore
    private let banners: BannerStore

    init(service: DataExportService = DataExportService(), identity: IdentityStore = .shared, banners: BannerStore = .shared) {
        self.service = service
        self.identity = identity
        self.banners = banners
    }

    nonisolated private static let folder = FileManager.default.temporaryDirectory.appending(path: "data-export", directoryHint: .isDirectory)

    /// The written file holds decrypted data, so it goes once the share sheet closes.
    nonisolated static func removeFiles() {
        try? FileManager.default.removeItem(at: folder)
    }

    var allSelected: Bool { selected.count == Module.allCases.count }

    var selectedPrivate: Int { selected.reduce(0) { $0 + (privateCounts[$1] ?? 0) } }

    /// Private records are selected but this device has no key to read them.
    var needsKey: Bool { identity.status == .needsRestore && selectedPrivate > 0 }

    func toggleAll() {
        selected = allSelected ? [] : Set(Module.allCases)
    }

    func loadPrivateCounts() async {
        await identity.initialized()
        privateCounts = await service.privateCounts()
        #if DEBUG
        if LaunchOptions.settingsSheet == "export-private" { privateCounts = [.library: 3, .routes: 1] }
        #endif
    }

    func export(now: Date = .now) async {
        let modules = Module.allCases.filter(selected.contains)
        guard !modules.isEmpty, !exporting else { return }
        exporting = true
        defer { exporting = false }

        let collected = await service.collect(modules)
        guard collected.failed.count < modules.count else {
            banners.error(t("dataExport.failed"))
            return
        }
        let package = ExportArchive.package(collected.data, meta: ExportFormat.Meta(exportedAt: ISODate.format(now), appVersion: AppInfo.version),
                                            issues: collected.issues, failedModules: collected.failed)
        do {
            Self.removeFiles()
            try FileManager.default.createDirectory(at: Self.folder, withIntermediateDirectories: true)
            let url = Self.folder.appending(path: package.filename)
            try package.data.write(to: url, options: .completeFileProtection)
            file = ExportedFile(url: url)
        } catch {
            banners.error(t("dataExport.failed"))
            return
        }

        if !collected.failed.isEmpty {
            let names = collected.failed.map { t("dataExport.modules.\($0.rawValue).title") }
            banners.show(t("dataExport.partial", ["modules": names.joined(separator: ", ")]), systemImage: "exclamationmark.triangle.fill")
        } else if !collected.issues.isEmpty {
            banners.show(t("dataExport.unreadable", ["count": collected.issues.count], count: collected.issues.count),
                         systemImage: "exclamationmark.triangle.fill")
        }
    }
}
