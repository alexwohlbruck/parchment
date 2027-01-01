import ParchmentKit
import SwiftUI

/// `QuickEditNew.vue`: a new place at the point under the centre pin: its type first, then places like it nearby, then
/// its details.
struct QuickEditNewView: View {
    @Environment(Router.self) private var router
    let query: QuickEditQuery

    @State private var preset: EditablePreset?
    @State private var tags: [String: String] = [:]
    /// Tags carried in from a place found on its own website, kept through a change of type.
    @State private var draft: [String: String] = [:]
    @State private var duplicates: [DuplicateCandidate] = []
    @State private var brandLogo: URL?
    @State private var upgrades = TagUpgradeCheck()
    @State private var submitting = false
    @Environment(\.openURL) private var openURL

    private let account = OsmAccountService.shared
    private let service = QuickEditService.shared
    @Environment(CentrePinStore.self) private var pin

    private var route: AppRoute { .quickEditNew(query) }
    private var start: Coordinates? { query.lat.flatMap { lat in query.lng.map { Coordinates(lat: lat, lng: $0) } } }
    private var point: Coordinates? { pin.owner == route ? pin.point : start }

    private var title: String {
        if tags["brand:wikidata"] != nil, let name = tags["name"]?.nilIfEmpty { return name }
        return preset?.name ?? t("quickEdit.addTitle")
    }

    var body: some View {
        Group {
            if account.isConnected { content } else { OsmConnectPrompt() }
        }
        .navigationTitle("quickEdit.addTitle")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: route) { await begin() }
        .onDisappear { pin.hide(for: route) }
    }

    private var content: some View {
        List {
            Group {
                if let preset {
                    Section {
                        QuickEditHeader(title: title, preset: preset.summary, brandLogo: tags["brand:wikidata"] != nil ? brandLogo : nil) {
                            Button("quickEdit.changeType") { self.preset = nil }.buttonStyle(.borderless).font(.footnote.weight(.medium))
                        }
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                    }
                    if !duplicates.isEmpty { DuplicateList(candidates: duplicates, edit: editInstead) }
                    QuickEditForm(preset: preset, tags: tags, point: point, upgrades: upgrades,
                                  sandbox: account.serverConfig?.sandboxHost, submitTitle: "quickEdit.submitAdd",
                                  submitting: submitting, set: { tags[$0] = $1 },
                                  brandApplied: { brandLogo = $0.logoUrl.flatMap(URL.init(string:)) }) { comment in
                        Task { await submit(comment.nilIfEmpty ?? t("quickEdit.defaultAddComment", ["name": tags["name"]?.nilIfEmpty ?? preset.name])) }
                    }
                } else {
                    Section {
                        VStack(alignment: .leading, spacing: 4) {
                            if let point {
                                Text(verbatim: ContextMenuItems.coordinatesLabel(point)).font(.headline.monospacedDigit())
                            }
                            Text("quickEdit.addDescription").font(.subheadline).foregroundStyle(.secondary)
                        }
                            .listRowBackground(Color.clear)
                            .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 4, trailing: 16))
                    }
                    PresetPicker(geometry: "point", onSelect: { choose($0, brand: nil) }, onSelectBrand: { choose($0.preset, brand: $0.brand) })
                }
            }
            .platterRows()
        }
        .listStyle(.insetGrouped)
        .task(id: tags) { await upgrades.check(tags) }
        .groupedList()
        .listSectionSpacing(.compact)
        .contentMargins(.top, 0, for: .scrollContent)
        .environment(\.defaultMinListRowHeight, 44)
        .scrollDismissesKeyboard(.interactively)
    }

    private func begin() async {
        preset = nil
        tags = [:]
        draft = [:]
        duplicates = []
        if let start { pin.show(for: route, at: start) }
        _ = await account.loadServerConfig()
        #if DEBUG
        if let launch = LaunchOptions.expandValue("preset") { choose(PresetSummary(id: launch, name: "", tags: [:]), brand: nil) }
        #endif
        guard let placeId = query.place, let unmapped = await service.webPlace(placeId)?.unmapped else { return }
        draft = unmapped["tags"]?.objectValue?.compactMapValues(\.stringValue) ?? [:]
        if let presetId = unmapped["presetId"]?.stringValue {
            choose(PresetSummary(id: presetId, name: "", tags: [:]), brand: nil)
        }
    }

    private func choose(_ summary: PresetSummary, brand: NsiBrand?) {
        Task {
            guard let next = try? await service.preset(summary.id) else { return }
            preset = next
            tags = TagEdits.retag(draft, from: nil, to: next.summary)
            if let brand {
                tags.merge(brand.tags) { _, chain in chain }
                brandLogo = brand.logoUrl.flatMap(URL.init(string:))
            }
            guard let point else { return }
            duplicates = await service.duplicates(lat: point.lat, lng: point.lng, presetId: next.id)
        }
    }

    private func editInstead(_ candidate: DuplicateCandidate) {
        let parts = candidate.osm.split(separator: "/")
        guard parts.count == 2, let type = OsmElementType(rawValue: String(parts[0])), let id = Int(parts[1]) else { return }
        router.replace(with: .quickEditElement(type: type, id: id))
    }

    private func submit(_ comment: String) async {
        guard let point else { return }
        submitting = true
        defer { submitting = false }
        let input = SubmitEditInput(comment: comment, action: "create",
                                    element: .init(type: "node", lat: point.lat, lon: point.lng, tags: tags), webPlaceId: query.place)
        do {
            let result = try await service.submit(input)
            let url = account.serverConfig.flatMap { URL(string: "\($0.serverUrl)/changeset/\(result.changesetId)") }
            BannerStore.shared.show(t("quickEdit.submitted"), actions: url.map { url in [.init(title: t("quickEdit.viewChangeset")) { openURL(url) }] } ?? [])
            router.replace(with: .map)
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? t("quickEdit.submitError"))
        }
    }
}
