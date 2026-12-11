import ParchmentKit
import SwiftUI

/// `NewOfflineMap.vue`: Save an area, or Edit one. The map moves under a fixed square; the sheet picks what to
/// include and shows what it will take.
struct NewOfflineMapView: View {
    @Environment(Router.self) private var router
    @Environment(WindowScope.self) private var scope
    let route: AppRoute

    private static let nameTimeout: Duration = .seconds(3)
    private static let sampleDebounce: Duration = .milliseconds(500)
    private static let moreLayerHues: [PaletteHue] = [.violet, .amber, .sky, .magenta, .olive, .periwinkle]

    @State private var options: [OfflineLayerOption] = []
    @State private var glyphs: String?
    @State private var selected: Set<String> = []
    @State private var features: Set<OfflinePackages.Feature> = Set(OfflinePackages.Feature.allCases)
    @State private var keepUntil: String?
    @State private var bounds: OfflineBounds?
    @State private var tileBytes: [String: Double] = [:]
    @State private var saving = false
    @State private var pickingDate = false
    @State private var prepared = false
    @State private var framedSquare: CGRect?

    private let store = OfflineStore.shared
    @Environment(MapStore.self) private var map
    private let connectivity = ConnectivityStore.shared

    private var editingId: String? {
        if case .offlineMapsEdit(let id) = route { id } else { nil }
    }

    private var editing: OfflineRegion? { editingId.flatMap(store.region) }

    var body: some View {
        Form {
            Section {
                Text("offlineMaps.new.hint")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 0, leading: 4, bottom: 0, trailing: 4))
            }
            Section("offlineMaps.new.layers") {
                ForEach(options) { option in
                    Toggle(isOn: binding(option)) {
                        Label {
                            Text(verbatim: label(option))
                        } icon: {
                            ItemIcon(option.icon ?? "Map", color: .cobalt, size: .xs, variant: .ghost)
                        }
                    }
                    .disabled(option.required)
                }
            }
            Section("offlineMaps.new.features") {
                ForEach(OfflinePackages.Feature.allCases) { feature in
                    Toggle(isOn: Binding(get: { features.contains(feature) },
                                         set: { if $0 { features.insert(feature) } else { features.remove(feature) } })) {
                        Label {
                            Text(verbatim: t("offlineMaps.features.\(feature.rawValue)"))
                        } icon: {
                            ItemIcon(systemImage: feature.systemImage, color: feature.color, size: .xs)
                        }
                    }
                }
            }
            Section {
                Menu {
                    KeepUntilMenuItems(selection: keepUntil, choose: { keepUntil = $0 }, pickDate: { pickingDate = true })
                } label: {
                    LabeledContent {
                        Text(verbatim: KeepUntilLabel.value(keepUntil))
                    } label: {
                        Label {
                            Text("offlineMaps.keep.title").foregroundStyle(.primary)
                        } icon: {
                            ItemIcon(systemImage: "calendar.badge.clock", color: .amber, size: .xs)
                        }
                    }
                }
            }
        }
        .environment(\.defaultMinListRowHeight, 44)
        .contentMargins(.top, 0, for: .scrollContent)
        .safeAreaInset(edge: .bottom, spacing: 0) { footer }
        .navigationTitle(editing.map { Text(verbatim: $0.name) } ?? Text("offlineMaps.new.title"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { SheetCloseRoom() }
        .sheet(isPresented: $pickingDate) {
            KeepUntilDateSheet(initial: keepUntil) { keepUntil = $0 }
        }
        .suppressesPoiTaps()
        .onAppear(perform: prepare)
        .onDisappear {
            store.frame = nil
            map.onCameraIdle = nil
        }
        .onChange(of: tooLarge, initial: true) { _, large in
            if store.frame != nil { store.frame = .init(tooLarge: large) }
        }
        .onChange(of: square) { _, square in reframe(to: square) }
        .task(id: SampleKey(bounds: bounds, chosen: chosen.map(\.id))) { await sample() }
    }

    // MARK: Setup

    /// The transit layer's option waits for Portolan's index; it joins the list, preselected as the others were.
    private func addTransitOption() async {
        guard await OfflineMapSources.shared.loadPortolan() else { return }
        let before = Set(options.map(\.id))
        let loaded = OfflineMapSources.shared.load(server: ServerStore.shared.selected)
        options = loaded.options
        guard editingId == nil else { return }
        let layers = LayersStore.shared.library
        let visible = Set(layers.groups.filter(\.visible).map(\.id) + layers.layers.filter(\.visible).map(\.id))
        selected.formUnion(options.map(\.id).filter { !before.contains($0) && visible.contains($0) })
    }

    private func prepare() {
        guard !prepared else { return frameNow() }
        if editingId != nil, editing == nil { return router.replace(with: .offlineMaps) }
        prepared = true
        let loaded = OfflineMapSources.shared.load(server: ServerStore.shared.selected)
        options = loaded.options
        glyphs = loaded.glyphs
        if let editing {
            selected = Set(editing.layers.map(\.id))
            let kinds = editing.packageKinds
            features = Set(OfflinePackages.Feature.allCases.filter { $0.packages.contains(where: kinds.contains) })
            keepUntil = editing.keepUntil
        } else {
            let layers = LayersStore.shared.library
            let visible = Set(layers.groups.filter(\.visible).map(\.id) + layers.layers.filter(\.visible).map(\.id))
            selected = Set(options.map(\.id).filter(visible.contains))
        }
        store.refreshFreeSpace()
        frameNow()
        Task { await addTransitOption() }
        if let editing {
            let b = editing.bounds
            map.engine?.fit(PlaceGeometry.Bounds(minLat: b.south, minLng: b.west, maxLat: b.north, maxLng: b.east), into: square)
        }
        Task {
            try? await Task.sleep(for: .milliseconds(50))
            measure()
        }
    }

    private func frameNow() {
        store.frame = .init(tooLarge: tooLarge)
        framedSquare = square
        map.onCameraIdle = { _ in measure() }
    }

    private var square: CGRect { RegionFrame.square(in: map.visibleArea) }

    /// The box of the square's four corners on the map.
    private func measure() {
        let rect = square
        guard rect.width > 0, let engine = map.engine else { return }
        let corners = [CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY),
                       CGPoint(x: rect.minX, y: rect.maxY), CGPoint(x: rect.maxX, y: rect.maxY)].compactMap(engine.coordinates(at:))
        guard corners.count == 4, let next = OfflineBounds.around(corners), next != bounds else { return }
        bounds = next
    }

    /// When the square changes size the same area stays inside it, once the sheet has settled.
    private func reframe(to next: CGRect) {
        Task {
            try? await Task.sleep(for: .milliseconds(150))
            guard next == square, let bounds, next.width > 0, framedSquare != next else { return }
            framedSquare = next
            map.engine?.fit(PlaceGeometry.Bounds(minLat: bounds.south, minLng: bounds.west, maxLat: bounds.north, maxLng: bounds.east), into: next)
            measure()
        }
    }

    // MARK: Choices

    private func binding(_ option: OfflineLayerOption) -> Binding<Bool> {
        Binding(get: { option.required || selected.contains(option.id) },
                set: { if $0 { selected.insert(option.id) } else { selected.remove(option.id) } })
    }

    private func label(_ option: OfflineLayerOption) -> String {
        switch option.id {
        case LayerOptions.basemapId: t("offlineMaps.layers.basemap")
        case LayerOptions.terrainId: t("offlineMaps.layers.terrain")
        default: option.name
        }
    }

    private var chosen: [OfflineLayerOption] { options.filter { $0.required || selected.contains($0.id) } }
    private var packages: [OfflinePackageKind] { OfflinePackages.kinds(features) }

    private var plan: RegionPlan.Plan? {
        bounds.map { RegionPlan.plan($0, options: chosen, sampledBytes: { tileBytes[$0.tiles[0]] }) }
    }

    private var parts: [StorageMeter.Part] {
        guard let plan, let bounds else { return [] }
        var more = Self.moreLayerHues.makeIterator()
        let layers = chosen.map { option -> StorageMeter.Part in
            let hue: PaletteHue = switch option.id {
            case LayerOptions.basemapId: .cobalt
            case LayerOptions.terrainId: .forest
            default: more.next() ?? .violet
            }
            return StorageMeter.Part(id: option.id, label: label(option), bytes: plan.optionBytes[option.id] ?? 0, hue: hue)
        }
        let uses = OfflinePackages.Feature.allCases.filter(features.contains).map { feature in
            StorageMeter.Part(id: feature.rawValue, label: t("offlineMaps.features.\(feature.rawValue)"),
                              bytes: OfflinePackages.estimateBytes(feature.packages, bounds: bounds), hue: feature == .search ? .coral : .teal)
        }
        return layers + uses
    }

    private var estimate: Double { parts.reduce(0) { $0 + $1.bytes } }

    private var tooLarge: Bool {
        guard let plan else { return false }
        return plan.isTooLarge || (store.freeBytes > 0 && estimate > Double(store.freeBytes))
    }

    private struct SampleKey: Equatable {
        var bounds: OfflineBounds?
        var chosen: [String]
    }

    /// One real tile per source under the frame's centre, once the frame and choices have settled.
    private func sample() async {
        try? await Task.sleep(for: Self.sampleDebounce)
        guard !Task.isCancelled, let bounds, let plan, !plan.isTooLarge else { return }
        for source in plan.sources where tileBytes[source.tiles[0]] == nil {
            if let bytes = await TileSampleService.shared.bytes(RegionPlan.sampleUrl(source, bounds)) {
                guard !Task.isCancelled else { return }
                tileBytes[source.tiles[0]] = bytes
            }
        }
    }

    // MARK: Footer

    private var footer: some View {
        VStack(alignment: .leading, spacing: 10) {
            summary
            if !connectivity.isOffline, !tooLarge, !parts.isEmpty {
                StorageMeter(parts: parts)
            }
            Button(action: save) {
                Label(editing == nil ? "offlineMaps.new.download" : "offlineMaps.new.saveChanges", systemImage: "arrow.down.circle")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            .disabled(bounds == nil || tooLarge || connectivity.isOffline || saving)
        }
        .padding(16)
        .glassEffect(.regular, in: .rect(cornerRadius: 28, style: .continuous))
        .padding(.horizontal, 8)
        .padding(.bottom, 8)
    }

    @ViewBuilder private var summary: some View {
        Group {
            if connectivity.isOffline {
                Text("offlineMaps.new.needsConnection").foregroundStyle(.secondary)
            } else if tooLarge {
                Text("offlineMaps.new.tooLarge").foregroundStyle(.red)
            } else {
                HStack {
                    Text(verbatim: t("offlineMaps.new.summary", ["size": FormatBytes.format(estimate),
                                                                 "width": Int((bounds.map(TileMath.boundsWidthKm) ?? 0).rounded())]))
                    Spacer(minLength: 8)
                    if store.freeBytes > 0 {
                        Text(verbatim: t("offlineMaps.new.free", ["size": FormatBytes.format(Double(store.freeBytes))]))
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .font(.footnote)
        .monospacedDigit()
    }

    // MARK: Saving

    private func save() {
        guard let bounds, !saving else { return }
        saving = true
        let input = OfflineAreaInput(bounds: bounds, options: chosen, packages: packages, keepUntil: keepUntil,
                                     estimatedBytes: estimate, glyphs: glyphs)
        let editingId = editing?.id
        Task {
            if let editingId {
                await store.edit(editingId, input)
            } else {
                _ = await store.create(input, name: await Self.name(at: bounds.center, places: scope.places))
            }
            if router.contentStack.dropLast().last == .offlineMaps { router.back() } else { router.replace(with: .offlineMaps) }
        }
    }

    /// The locality under the frame's centre, else its neighbourhood or region; the default after 3 s or a failure.
    private static func name(at point: Coordinates, places: PlaceService) async -> String {
        let lookup = Task { try? await places.reverseGeocode(point) }
        let timeout = Task {
            try? await Task.sleep(for: nameTimeout)
            lookup.cancel()
        }
        let place = await lookup.value
        timeout.cancel()
        let address = place?.address?.value
        return [address?.locality, address?.neighborhood, address?.region].compactMap { $0?.nilIfEmpty }.first
            ?? t("offlineMaps.new.defaultName")
    }
}
