import SwiftUI

/// The satellite imagery stack, top source first (`ImageryStackEditor` on the web's Appearance page): drag to reorder,
/// swipe or Edit to remove, and Add from the toolbar, which also opens the layer editor on a new source.
struct SatelliteImageryPage: View {
    @Bindable private var map = MapSettingsStore.shared
    private let layers = LayersStore.shared

    /// Photorealistic 3D is offered only to premium users, once the engine draws it.
    static var photorealistic: Bool {
        ImageryStack.canPickPhotorealistic(premium: AuthStore.shared.hasPermission(.only(.premiumPhotorealistic3d)))
    }

    var body: some View {
        let available = ImageryStack.available(layers.library.layers, photorealistic: Self.photorealistic)
        let stack = map.satelliteImagery.compactMap { id in available.first { $0.id == id } }
        let unused = available.filter { !map.satelliteImagery.contains($0.id) }
        List {
            if !stack.isEmpty {
                Section {
                    ForEach(stack, id: \.id) { layer in
                        Text(verbatim: layer.name)
                    }
                    .onMove { from, to in
                        var order = stack.map(\.id)
                        order.move(fromOffsets: from, toOffset: to)
                        map.satelliteImagery = ImageryStack.reorder(map.satelliteImagery, shownOrder: order)
                    }
                    .onDelete { offsets in
                        let removed = Set(offsets.map { stack[$0].id })
                        map.satelliteImagery.removeAll(where: removed.contains)
                    }
                } footer: {
                    Text("settings.mapSettings.style.imagery.description")
                }
            }
        }
        .overlay {
            if stack.isEmpty {
                ContentUnavailableView("settings.mapSettings.style.imagery.empty", systemImage: "square.2.layers.3d")
            }
        }
        .navigationTitle("settings.mapSettings.style.imagery.title")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    ForEach(unused, id: \.id) { layer in
                        Button(layer.name) { map.satelliteImagery.append(layer.id) }
                    }
                    if !unused.isEmpty { Divider() }
                    Button("settings.mapSettings.style.imagery.create", systemImage: "square.and.pencil") {
                        Router.shared.push(.layerEditorNew(imagery: true))
                    }
                } label: {
                    Label("settings.mapSettings.style.imagery.add", systemImage: "plus")
                }
            }
            if !stack.isEmpty {
                ToolbarItem(placement: .primaryAction) { EditButton() }
            }
        }
    }
}
