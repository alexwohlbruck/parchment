import SwiftUI

enum LayerSelectorTab: String, CaseIterable, Identifiable {
    case map, collections, canvases

    var id: Self { self }

    var title: LocalizedStringKey {
        switch self {
        case .map: "layers.selector.tabs.map"
        case .collections: "layers.selector.tabs.collections"
        case .canvases: "layers.selector.tabs.canvases"
        }
    }
}

/// The map's layer selector: Map, Collections and Canvases tabs in a sheet that fits its content (`LayerSelector.vue`).
struct LayerSelector: View {
    private static let minContentHeight: CGFloat = 260

    @State private var tab = LayerSelector.initialTab
    @State private var expanded: Set<String> = LayerSelector.initialExpanded
    /// The tab row and the active tab's content, as tall as the sheet needs to show them whole.
    @State private var fittedHeight: CGFloat = 0
    @State private var isFull = LayerSelector.opensFull

    @Bindable private var settings = MapSettingsStore.shared
    private let layers = LayersStore.shared
    private let appearances = LayerAppearanceStore.shared
    private let mapTime = MapTimeStore.shared
    @Environment(MapStore.self) private var map
    private let styles = BasemapStyleService.shared
    private let saved = SavedPlacesStore()

    var body: some View {
        NavigationStack {
            ScrollView {
                content
                    .padding(.horizontal, 16)
                    .padding(.bottom, 16)
                    .frame(minHeight: Self.minContentHeight, alignment: .top)
            }
            .onScrollGeometryChange(for: CGFloat.self) { geometry in
                geometry.contentSize.height + geometry.contentInsets.top
            } action: { _, height in
                fittedHeight = height
            }
            .safeAreaBar(edge: .top, spacing: 0) {
                Picker("layers.title", selection: $tab) {
                    ForEach(LayerSelectorTab.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .padding(.horizontal, 16)
                .padding(.bottom, 12)
            }
            .scrollEdgeEffectStyle(.hard, for: .top)
            .navigationTitle("layers.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(role: .close) { map.isLayerSelectorOpen = false }
                }
            }
        }
        .sheetDetents([fitted, .large], selection: detent)
        .presentationBackgroundInteraction(.enabled(upThrough: fitted))
        .presentationDragIndicator(.visible)
    }

    private var fitted: PresentationDetent {
        .height(max(fittedHeight, Self.minContentHeight))
    }

    private var detent: Binding<PresentationDetent> {
        Binding(get: { isFull ? .large : fitted }, set: { isFull = $0 == .large })
    }

    @ViewBuilder
    private var content: some View {
        switch tab {
        case .map: mapTab
        case .collections:
            if let projection = saved.projection {
                SavedPlacesSelector(projection: projection, placeCount: projection.rows.reduce(0) { $0 + $1.count })
            } else {
                ContentUnavailableView(
                "layers.selector.emptyCollections.title",
                systemImage: "bookmark",
                description: Text("layers.selector.emptyCollections.description")
                )
            }
        case .canvases:
            if !CanvasesStore.shared.unarchived.isEmpty {
                CanvasesSelector(canvases: CanvasesStore.shared.canvases.filter { !$0.isArchived }.sorted { $0.updatedAt > $1.updatedAt })
            } else {
                ContentUnavailableView(
                "canvases.empty.title",
                systemImage: "paintbrush.pointed",
                description: Text("canvases.empty.description")
                )
            }
        }
    }

    private var mapTab: some View {
        VStack(alignment: .leading, spacing: 20) {
            section("layers.selector.baseMap") {
                BasemapPicker(selection: $settings.basemap, imageryAvailable: imageryAvailable)
            }
            section("layers.selector.overlays") {
                VStack(spacing: 0) {
                    ForEach(Array(nodes.enumerated()), id: \.element.id) { index, node in
                        if index > 0 { Divider().padding(.leading, 58) }
                        LayerSelectorRow(
                            node: node,
                            isExpanded: expanded.contains(node.id),
                            onToggleExpanded: { toggleExpanded(node.id) },
                            previewPaths: styles.appearancePreviewPaths()
                        )
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                    }
                }
                .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 16, style: .continuous))
            }
            if mapTime.isActive {
                section("layers.time.title") {
                    MapTimeControl()
                        .padding(12)
                        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 16, style: .continuous))
                }
            }
        }
        .animation(.snappy, value: expanded)
    }

    private func section(_ title: LocalizedStringKey, @ViewBuilder content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.footnote.weight(.medium))
                .foregroundStyle(.secondary)
                .padding(.leading, 4)
                .accessibilityAddTraits(.isHeader)
            content()
        }
    }

    private var nodes: [SelectorNode] {
        SelectorNodes.overlays(
            settings: settings,
            layers: layers,
            appearances: appearances,
            showsAll: Self.showsAllLayers,
            expand: { expanded.insert($0) },
            isExpanded: { expanded.contains($0) }
        )
    }

    private var imageryAvailable: Bool {
        !ImageryStack.resolve(settings.satelliteImagery, layers: ImageryStack.available(layers.library.layers)).isEmpty
    }

    private func toggleExpanded(_ id: String) {
        if expanded.contains(id) { expanded.remove(id) } else { expanded.insert(id) }
    }

    private static var initialTab: LayerSelectorTab {
        #if DEBUG
        if let tab = LaunchOptions.layers.flatMap(LayerSelectorTab.init) { return tab }
        #endif
        return .map
    }

    private static var initialExpanded: Set<String> {
        #if DEBUG
        if let id = LaunchOptions.expand { return [id] }
        #endif
        return []
    }

    private static var opensFull: Bool {
        #if DEBUG
        LaunchOptions.layers != nil && LaunchOptions.sheet == "full"
        #else
        false
        #endif
    }

    private static var showsAllLayers: Bool {
        #if DEBUG
        LaunchOptions.allLayers
        #else
        false
        #endif
    }
}

extension View {
    /// Presents the layer selector over this view while it's open.
    func layerSelectorSheet(when presenting: Bool = true) -> some View {
        modifier(LayerSelectorSheet(presenting: presenting))
    }
}

private struct LayerSelectorSheet: ViewModifier {
    let presenting: Bool
    @Environment(MapStore.self) private var map

    func body(content: Content) -> some View {
        content.sheet(isPresented: Binding(
            get: { presenting && map.isLayerSelectorOpen },
            set: { if !$0 { map.isLayerSelectorOpen = false } }
        )) {
            LayerSelector()
        }
    }
}
