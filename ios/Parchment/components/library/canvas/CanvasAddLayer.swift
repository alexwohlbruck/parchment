import ParchmentKit
import SwiftUI
import UniformTypeIdentifiers

/// What Add a layer opens: a picker over the user's library, or the data sources.
enum CanvasAddStep: String, Identifiable {
    case collection, route, library, sources
    var id: String { rawValue }
}

/// `addMenuItems`: From your library and Bring in data.
struct CanvasAddMenu: View {
    @Environment(Router.self) private var router
    @Binding var step: CanvasAddStep?
    let canvasId: String
    let addPeople: () -> Void

    var body: some View {
        Section("canvases.add.groups.yours") {
            Button("canvases.add.options.collection.title", systemImage: "bookmark") { step = .collection }
            Button("canvases.add.options.route.title", systemImage: "point.topleft.down.to.point.bottomright.curvepath") { step = .route }
            Button("canvases.add.options.library.title", systemImage: "square.3.layers.3d") { step = .library }
            Button("canvases.add.options.people.title", systemImage: "person.2", action: addPeople)
        }
        Section("canvases.add.groups.data") {
            Button("canvases.add.options.sources.title", systemImage: "cylinder.split.1x2") { step = .sources }
            Button("canvases.add.options.style.title", systemImage: "pencil.line") { router.push(.layerEditorNew(canvas: canvasId)) }
        }
    }
}

/// `AddCanvasLayerDialog.vue`: a searchable list of the user's collections, routes or layers; a tap adds one.
struct CanvasLayerPicker: View {
    let step: CanvasAddStep
    let editor: CanvasEditorStore
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    private struct Item: Identifiable {
        var id: String
        var name: String
        var look: IconLook
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    if items.isEmpty {
                        Text(t(emptyKey)).foregroundStyle(.secondary).frame(minHeight: 44)
                    }
                    ForEach(filtered) { item in
                        Button {
                            editor.addBorrowed(kind, item.id)
                            dismiss()
                        } label: {
                            Label {
                                Text(verbatim: item.name).foregroundStyle(.primary)
                            } icon: {
                                ItemIcon(look: item.look, size: .xs)
                            }
                        }
                        .frame(minHeight: 44)
                    }
                } footer: {
                    Text(t("canvases.add.options.\(step.rawValue).description"))
                }
            }
            .environment(\.defaultMinListRowHeight, 44)
            .tint(.primary)
            .searchable(text: $query, prompt: Text("general.search"))
            .navigationTitle(Text(t("canvases.add.options.\(step.rawValue).title")))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(role: .close) { dismiss() } } }
        }
    }

    private var kind: CanvasLayer.Kind {
        switch step {
        case .collection: .collection
        case .route: .route
        default: .library
        }
    }

    private var emptyKey: String {
        switch step {
        case .collection: "canvases.add.noCollections"
        case .route: "canvases.add.noRoutes"
        default: "canvases.add.noLayers"
        }
    }

    private var items: [Item] {
        switch step {
        case .collection:
            CollectionsStore.shared.collections.filter { !$0.locked }.map { Item(id: $0.id, name: CollectionDisplay.title($0), look: CollectionDisplay.icon($0)) }
        case .route:
            RoutesStore.shared.routes.map { Item(id: $0.id, name: RouteEnvelope.title($0), look: IconLook(icon: "Route", iconPack: .lucide, color: "cobalt")) }
        default:
            LayersStore.shared.library.layers.filter { !OverlayLayers.nonOverlayTypes.contains($0.type) }
                .map { Item(id: $0.id, name: $0.name, look: IconLook(icon: "Layers", iconPack: .lucide, color: "iris")) }
        }
    }

    private var filtered: [Item] {
        let needle = query.trimmingCharacters(in: .whitespaces).lowercased()
        return needle.isEmpty ? items : items.filter { $0.name.lowercased().contains(needle) }
    }
}

/// `CanvasDataSourcesDialog.vue`: the curated library, a file or a link, and the connectors to come.
struct CanvasDataSources: View {
    let editor: CanvasEditorStore
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var link = ""
    @State private var importing = false
    @State private var busy: String?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    let sources = CanvasImport.search(query) { t($0.nameKey) + " " + t($0.descriptionKey) }
                    if sources.isEmpty { Text("canvases.sources.noResults").foregroundStyle(.secondary) }
                    ForEach(sources) { source in
                        Button {
                            editor.addSource(source)
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                ItemIcon(source.icon, iconPack: .lucide, color: .iris, size: .sm)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(t(source.nameKey)).foregroundStyle(.primary)
                                    Text(t(source.descriptionKey)).font(.subheadline).foregroundStyle(.secondary)
                                    Text(verbatim: source.provider).font(.caption).foregroundStyle(.tertiary)
                                }
                            }
                        }
                    }
                } header: {
                    Text("canvases.sources.sections.library")
                } footer: {
                    Text("canvases.sources.description")
                }
                Section {
                    Button {
                        importing = true
                    } label: {
                        HStack(spacing: 12) {
                            ItemIcon("FileUp", iconPack: .lucide, color: .cobalt, size: .sm)
                            VStack(alignment: .leading, spacing: 1) {
                                Text("canvases.add.options.import.title").foregroundStyle(.primary)
                                Text("canvases.add.options.import.description").font(.subheadline).foregroundStyle(.secondary)
                            }
                            Spacer(minLength: 0)
                            if busy == "file" { ProgressView() }
                        }
                    }
                    .disabled(busy != nil)
                    HStack {
                        TextField("canvases.sources.urlPlaceholder", text: $link)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .submitLabel(.go)
                            .onSubmit(fetchLink)
                        if busy == "link" {
                            ProgressView()
                        } else {
                            Button(action: fetchLink) { Image(systemName: "arrow.right.circle.fill").font(.title3) }
                                .buttonStyle(.borderless)
                                .disabled(link.trimmingCharacters(in: .whitespaces).isEmpty || busy != nil)
                                .accessibilityLabel(Text("general.add"))
                        }
                    }
                    .frame(minHeight: 44)
                } header: {
                    Text("canvases.sources.uploadDirectly")
                } footer: {
                    Text("canvases.sources.formats")
                }
                Section("canvases.sources.connectToSource") {
                    ForEach(CanvasImport.connectors, id: \.name) { connector in
                        Button {
                            editor.banners.show(String(localized: "canvases.sources.connectorSoon"))
                        } label: {
                            HStack(spacing: 12) {
                                ItemIcon(connector.icon, iconPack: .lucide, color: .parchment, size: .sm)
                                Text(verbatim: connector.name).foregroundStyle(.primary)
                                Spacer()
                                Image(systemName: "lock.fill").foregroundStyle(.tertiary)
                            }
                        }
                    }
                }
            }
            .environment(\.defaultMinListRowHeight, 44)
            .tint(.primary)
            .searchable(text: $query, prompt: Text("canvases.sources.search"))
            .navigationTitle(Text("canvases.sources.title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(role: .close) { dismiss() } } }
            .fileImporter(isPresented: $importing, allowedContentTypes: Self.types) { result in
                guard case .success(let url) = result else { return }
                run("file") { try await GeoImportService.shared.read(file: url) }
            }
        }
    }

    static let types: [UTType] = [
        UTType(filenameExtension: "geojson") ?? .json, UTType(filenameExtension: "kml") ?? .xml, UTType(filenameExtension: "gpx") ?? .xml,
        UTType(importedAs: "com.google.earth.kmz"), .commaSeparatedText, .tabSeparatedText, .json,
    ]

    private func fetchLink() {
        let url = link
        run("link") { try await GeoImportService.shared.fetch(url) }
    }

    /// A second tap while reading does nothing; errors read as `canvases.import.errors.<key>`.
    private func run(_ kind: String, _ read: @escaping () async throws -> GeoRead.Result) {
        guard busy == nil else { return }
        busy = kind
        Task {
            defer { busy = nil }
            do {
                editor.addImport(try await read())
                dismiss()
            } catch let error as GeoRead.ImportError {
                editor.banners.error(t("canvases.import.errors.\(error.key)"))
            } catch {
                editor.banners.error(t(kind == "link" ? "canvases.import.errors.fetchFailed" : "canvases.import.errors.failed"))
            }
        }
    }
}
