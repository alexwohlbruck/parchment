import ParchmentKit
import SwiftUI

/// `QuickEditElement.vue`: an OpenStreetMap element's tags as a form, with Change type, Mark as closed and every tag,
/// saved as the user's account.
struct QuickEditElementView: View {
    @Environment(Router.self) private var router
    let type: OsmElementType
    let id: Int
    let place: String?

    private enum Mode { case form, type, closed }

    @State private var loading = true
    @State private var loadError: String?
    @State private var element: OsmLiveElement?
    @State private var preset: EditablePreset?
    @State private var tags: [String: String] = [:]
    @State private var pending = false
    @State private var mode = Mode.form
    @State private var submitting = false
    @State private var brandLogo: URL?
    @State private var upgrades = TagUpgradeCheck()
    @Environment(\.openURL) private var openURL

    private let account = OsmAccountService.shared
    private let service = QuickEditService.shared
    @Environment(CentrePinStore.self) private var pin

    private var route: AppRoute { .quickEditElement(type: type, id: id, place: place) }
    private var displayName: String { tags["name"]?.nilIfEmpty ?? preset?.name ?? "\(type.rawValue)/\(id)" }
    private var formPoint: Coordinates? { pin.owner == route ? pin.point : origin }
    private var origin: Coordinates? { element.flatMap { e in e.lat.flatMap { lat in e.lon.map { Coordinates(lat: lat, lng: $0) } } } }

    var body: some View {
        Group {
            if !account.isConnected {
                OsmConnectPrompt()
            } else if loading {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let loadError {
                ContentUnavailableView("quickEdit.loadErrorTitle", systemImage: "exclamationmark.triangle", description: Text(verbatim: loadError))
            } else if let element {
                content(element)
            }
        }
        .navigationTitle("quickEdit.editPlace")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: route) { await load() }
        .onDisappear { pin.hide(for: route) }
    }

    private func content(_ element: OsmLiveElement) -> some View {
        List {
            Group {
                Section {
                    QuickEditHeader(title: displayName, preset: preset?.summary, brandLogo: tags["brand:wikidata"] != nil ? brandLogo : nil) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(verbatim: t("quickEdit.editingElement", ["element": "\(element.type) \(element.id)"]))
                            HStack(spacing: 14) {
                                Button(mode == .type ? "general.cancel" : "quickEdit.changeType") { toggle(.type) }
                                if TagEdits.isBusiness(tags), mode != .type {
                                    Button(mode == .closed ? "general.cancel" : "quickEdit.closed.action") { toggle(.closed) }
                                }
                            }
                            .buttonStyle(.borderless)
                            .font(.footnote.weight(.medium))
                        }
                    }
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                }
                switch mode {
                case .type:
                    PresetPicker(geometry: element.type == "node" ? "point" : nil, onSelect: { choose($0) }, onSelectBrand: { choose($0) })
                case .closed:
                    ClosedForm(name: displayName, tags: tags, closedTags: TagEdits.markClosed(tags, checkDate: TagEdits.today()),
                               sandbox: account.serverConfig?.sandboxHost, submitting: submitting, replaced: { toggle(.type) }) { comment in
                        Task { await submit(TagEdits.markClosed(tags, checkDate: TagEdits.today()),
                                            comment: comment.nilIfEmpty ?? t("quickEdit.closed.defaultComment", ["name": displayName])) }
                    }
                case .form:
                    Section {
                        if pending { Label("quickEdit.pendingNotice", systemImage: "clock") }
                        if element.type == "node" {
                            Label("quickEdit.dragHint", systemImage: "hand.draw")
                        } else {
                            Label("quickEdit.geometryNotice", systemImage: "info.circle")
                        }
                    }
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    QuickEditForm(preset: preset, tags: tags, point: formPoint, upgrades: upgrades,
                                  sandbox: account.serverConfig?.sandboxHost, submitTitle: "quickEdit.submitEdit",
                                  submitting: submitting, set: set, brandApplied: { brandLogo = $0.logoUrl.flatMap(URL.init(string:)) }) { comment in
                        Task { await submit(tags, comment: comment.nilIfEmpty ?? t("quickEdit.defaultEditComment", ["name": displayName])) }
                    }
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

    private func set(_ key: String, _ value: String?) { tags[key] = value }

    private func toggle(_ next: Mode) { mode = mode == next ? .form : next }

    private func choose(_ summary: PresetSummary) {
        Task {
            guard let next = try? await service.preset(summary.id) else { return }
            tags = TagEdits.retag(tags, from: preset?.summary, to: next.summary)
            preset = next
            mode = .form
        }
    }

    private func choose(_ choice: BrandChoice) {
        Task {
            guard let next = try? await service.preset(choice.preset.id) else { return }
            tags = TagEdits.retag(tags, from: preset?.summary, to: next.summary).merging(choice.brand.tags) { _, brand in brand }
            preset = next
            brandLogo = choice.brand.logoUrl.flatMap(URL.init(string:))
            mode = .form
        }
    }

    private func load() async {
        guard account.isConnected else { return loading = false }
        loading = true
        defer { loading = false }
        async let config = account.loadServerConfig()
        do {
            let response = try await service.element(type, id)
            _ = await config
            element = response.element
            preset = response.preset
            tags = response.element.tags
            if let edit = await service.pendingEdit(type, id) {
                pending = true
                tags.merge(edit.tags) { _, pending in pending }
            }
            if let place { await takeOver(place) }
            #if DEBUG
            if LaunchOptions.expand?.split(separator: ",").contains("closed") == true { mode = .closed }
            #endif
            if let origin { pin.show(for: route, at: origin) }
        } catch let error as ApiError where (error.statusCode == 404 || error.statusCode == 410) && place != nil {
            await addInstead(place!)
        } catch {
            loadError = (error as? ApiError)?.message ?? t("quickEdit.loadError")
        }
    }

    /// A business found on its own site that now occupies this element's address fills the form.
    private func takeOver(_ placeId: String) async {
        guard let unmapped = await service.webPlace(placeId)?.unmapped, let replaces = unmapped["replaces"],
              replaces["type"]?.stringValue == type.rawValue, replaces["id"]?.numberValue.map({ Int($0) }) == id
        else { return }
        tags = unmapped["tags"]?.objectValue?.compactMapValues(\.stringValue) ?? [:]
        if let presetId = unmapped["presetId"]?.stringValue, let next = try? await service.preset(presetId) {
            tags = TagEdits.retag(tags, from: preset?.summary, to: next.summary)
            preset = next
        }
    }

    /// The element is gone from OSM, so the business goes in as a new place.
    private func addInstead(_ placeId: String) async {
        guard let center = await service.webPlace(placeId)?.geometry?.value.center else { return }
        router.replace(with: .quickEditNew(QuickEditQuery(lat: center.lat, lng: center.lng, place: placeId)))
    }

    private func submit(_ next: [String: String], comment: String) async {
        guard let element else { return }
        submitting = true
        defer { submitting = false }
        let input = SubmitEditInput(comment: comment, action: "modify",
                                    element: .init(type: element.type, id: element.id, version: element.version, lat: moved?.lat, lon: moved?.lng, tags: next),
                                    webPlaceId: place)
        do {
            let result = try await service.submit(input)
            announce(result)
            router.back()
        } catch let error as ApiError where error.statusCode == 409 {
            BannerStore.shared.error(t("quickEdit.conflictError"))
            mode = .form
            if let live = try? await service.element(type, id) {
                self.element = live.element
                tags = live.element.tags
            }
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? t("quickEdit.submitError"))
        }
    }

    private func announce(_ result: SubmitEditResult) {
        let url = account.serverConfig.flatMap { URL(string: "\($0.serverUrl)/changeset/\(result.changesetId)") }
        BannerStore.shared.show(t("quickEdit.submitted"), actions: url.map { url in [.init(title: t("quickEdit.viewChangeset")) { openURL(url) }] } ?? [])
    }

    /// Where the node now is, when the map moved under the pin.
    private var moved: Coordinates? {
        guard pin.owner == route, let point = pin.point, let origin, Self.moved(origin, point) else { return nil }
        return point
    }

    /// Under a centimetre is the pin settling, not a move.
    static func moved(_ a: Coordinates, _ b: Coordinates) -> Bool {
        abs(a.lat - b.lat) > 1e-7 || abs(a.lng - b.lng) > 1e-7
    }
}
