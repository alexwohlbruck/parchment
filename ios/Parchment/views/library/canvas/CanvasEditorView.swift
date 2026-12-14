import ParchmentKit
import SwiftUI

/// `CanvasEditor.vue`: the canvas's header with its save status, the stack, and the More menu. The map draws the
/// working copy while the page is open; leaving flushes the save and hands the map back.
struct CanvasEditorView: View {
    let route: AppRoute

    @State private var editor: CanvasEditorStore?
    @State private var actions = CanvasActions()
    @State private var renaming: CanvasRename?
    @State private var adding: CanvasAddStep?
    private let store = CanvasesStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        Group {
            if let editor {
                content(editor)
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .canvasActions(actions)
        .task(id: "\(id)|\(store.accountId ?? "")") {
            guard store.accountId != nil else { return }
            let editor = self.editor?.id == id ? self.editor! : CanvasEditorStore(id: id)
            self.editor = editor
            await editor.open()
        }
        .onDisappear { if editor?.hasPage != true { editor?.close() } }
        .onChange(of: editor?.phase == .ready && store.canvas(id) == nil) { _, deleted in
            if deleted { router.back() }
        }
    }

    private var id: String {
        if case .canvasEditor(let id) = route { return id }
        return ""
    }

    @ViewBuilder
    private func content(_ editor: CanvasEditorStore) -> some View {
        switch editor.phase {
        case .notFound:
            ContentUnavailableView(String(localized: "canvases.notFound"), systemImage: "square.3.layers.3d")
        case .failed where editor.canvas == nil:
            ContentUnavailableView(String(localized: "canvases.loadFailed"), systemImage: "exclamationmark.triangle")
        case .loading where editor.canvas == nil:
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        default:
            stack(editor)
                .toolbar { toolbar(editor) }
                .declaresSheetClose()
                .sheet(item: Binding(get: { editor.exported.map(ExportedFile.init) }, set: { if $0 == nil { editor.exported = nil } })) { file in
                    ActivityView(url: file.url, title: editor.title).presentationDetents([.medium, .large])
                }
                .alert(renaming.map { Text($0.title) } ?? Text(verbatim: ""), isPresented: Binding(get: { renaming != nil }, set: { if !$0 { renaming = nil } })) {
                    TextField(String(localized: "canvases.annotations.name"), text: Binding(get: { renaming?.name ?? "" }, set: { renaming?.name = $0 }))
                    Button("general.cancel", role: .cancel) {}
                    Button("general.save") { if let renaming { editor.rename(renaming.id, renaming.name) } }
                }
        }
    }

    private func stack(_ editor: CanvasEditorStore) -> some View {
        ScrollViewReader { proxy in
        List {
            Group {
                if let inspected = editor.inspected {
                    CanvasFeatureCallout(feature: inspected.feature) { editor.closeCallout() }
                }
                Section {
                    if editor.entries.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("canvases.stack.empty")
                                Text("canvases.stack.emptyHint").font(.subheadline).foregroundStyle(.secondary)
                            }
                            Menu { CanvasAddMenu(step: $adding, canvasId: editor.id, addPeople: editor.addPeople) } label: {
                                Label("canvases.add.trigger", systemImage: "plus")
                            }
                            .actionButton()
                        }
                        .padding(.vertical, 6)
                    } else {
                        CanvasStackRows(entries: editor.entries, groupId: nil, editor: editor, renaming: $renaming)
                    }
                } header: {
                    HStack {
                        Text("canvases.stack.title")
                        Spacer()
                        Menu {
                            Button("canvases.groups.add", systemImage: "folder.badge.plus") { editor.addGroup() }
                            CanvasAddMenu(step: $adding, canvasId: editor.id, addPeople: editor.addPeople)
                        } label: {
                            Image(systemName: "plus").imageScale(.large).frame(width: 44, height: 44).contentShape(.rect)
                        }
                        .accessibilityLabel(Text("canvases.add.trigger"))
                    }
                }
            }
            .bareRows()
        }
        .listStyle(.plain)
        .contentMargins(.top, 0, for: .scrollContent)
        .environment(\.defaultMinListRowHeight, 44)
        .onChange(of: editor.freshId) { _, id in
            guard let id else { return }
            withAnimation { proxy.scrollTo(id) }
        }
        }
        .navigationDestination(item: Binding(get: { editor.pageMarkId.map(MarkPageId.init) },
                                             set: { if $0 == nil, editor.pageMarkId != nil { editor.closeMarkPage() } })) { page in
            CanvasMarkPage(editor: editor, id: page.id)
        }
        .navigationDestination(item: Binding(get: { editor.settingsLayerId.map(MarkPageId.init) }, set: { editor.settingsLayerId = $0?.id })) { page in
            CanvasDataLayerSettings(editor: editor, id: page.id)
        }
        .navigationDestination(item: Binding(get: { editor.tableLayerId.map(MarkPageId.init) }, set: { editor.tableLayerId = $0?.id })) { page in
            CanvasAttributeTable(editor: editor, id: page.id)
        }
        .sheet(item: $adding) { step in
            Group {
                if step == .sources { CanvasDataSources(editor: editor) } else { CanvasLayerPicker(step: step, editor: editor) }
            }
            .presentationDetents([.large])
        }
    }

    @ToolbarContentBuilder
    private func toolbar(_ editor: CanvasEditorStore) -> some ToolbarContent {
        ToolbarItem(placement: .principal) { CanvasEditorHeader(editor: editor) }
        BarItem(placement: .topBarTrailing) {
            Button("canvases.toolbar.undoEdit", systemImage: "arrow.uturn.backward") { editor.undo() }
                .disabled(!editor.canUndo)
            Button("canvases.toolbar.redoEdit", systemImage: "arrow.uturn.forward") { editor.redo() }
                .disabled(!editor.canRedo)
        }
        if let canvas = editor.canvas {
            BarItem(placement: .topBarTrailing) {
                Menu {
                    CanvasEditorMenu(editor: editor, canvas: canvas, actions: actions)
                } label: {
                    Label("general.more", systemImage: "ellipsis")
                }
            }
        }
        SheetCloseItem()
    }
}

private struct MarkPageId: Identifiable, Hashable {
    let id: String
}

private struct ExportedFile: Identifiable {
    let url: URL
    var id: String { url.absoluteString }
}

/// The icon with its save status, the name with a lock for a private canvas, and the description.
private struct CanvasEditorHeader: View {
    let editor: CanvasEditorStore

    var body: some View {
        HStack(spacing: 8) {
            if let canvas = editor.canvas {
                ItemIcon(look: CanvasEnvelope.icon(canvas), size: .xs)
                    .overlay(alignment: .bottomTrailing) { badge.offset(x: 5, y: 5) }
            }
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 3) {
                    Text(verbatim: editor.title).font(.headline).lineLimit(1)
                    if editor.canvas?.isPrivate == true {
                        Image(systemName: "lock.fill").scaledFont(10, relativeTo: .caption2).foregroundStyle(.secondary)
                            .accessibilityLabel(Text("library.privacy.schemes.user-e2ee.title"))
                    }
                }
                if let description = editor.canvas?.metadata.description?.nilIfEmpty {
                    Text(verbatim: description).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var badge: some View {
        let (symbol, color, label): (String, Color, LocalizedStringKey) = switch editor.status {
        case .saving: ("icloud.and.arrow.up", .secondary, "canvases.saving")
        case .savedLocally: ("icloud.slash", .orange, "canvases.savedLocally")
        case .saved: ("checkmark.icloud", .secondary, "canvases.saved")
        }
        return Image(systemName: symbol)
            .font(.system(size: 9, weight: .semibold))
            .foregroundStyle(color)
            .padding(2)
            .background(Color.knockout, in: .circle)
            .symbolEffect(.pulse, isActive: editor.status == .saving)
            .accessibilityLabel(Text(label))
            .accessibilityAddTraits(.updatesFrequently)
    }
}

/// `CanvasContextMenu.vue`.
private struct CanvasEditorMenu: View {
    let editor: CanvasEditorStore
    let canvas: SavedCanvas
    let actions: CanvasActions

    var body: some View {
        Menu("canvases.mapSettings.title", systemImage: "map") {
            Toggle("canvases.mapSettings.override", isOn: Binding(get: { editor.overridesMap }, set: { editor.setOverride($0) }))
            Divider()
            ForEach(Self.settings, id: \.key) { setting in
                Toggle(setting.label, isOn: Binding(get: { editor.mapSetting(setting.key) }, set: { editor.setMapSetting(setting.key, $0) }))
                    .disabled(!editor.overridesMap)
            }
        }
        .menuActionDismissBehavior(.disabled)
        Button("canvases.view.set", systemImage: "camera.viewfinder") { editor.setStartingView() }
        if editor.hasStartingView {
            Button("canvases.view.clear", systemImage: "arrow.uturn.backward") { editor.resetStartingView() }
        }
        Divider()
        Menu("geoFile.export", systemImage: "square.and.arrow.up") {
            ForEach(CanvasGeo.Format.allCases, id: \.self) { format in
                Button(t("geoFile.formats.\(format.rawValue)")) { editor.export(format) }
            }
        }
        if !canvas.undecryptable {
            Button("canvases.dialog.editTitle", systemImage: "info.circle") { actions.rename(canvas) }
        }
        Button(canvas.isArchived ? "general.unarchive" : "general.archive", systemImage: canvas.isArchived ? "tray.and.arrow.up" : "archivebox") {
            actions.setArchived(canvas, !canvas.isArchived)
        }
        Button("general.delete", systemImage: "trash", role: .destructive) { actions.confirmDelete(canvas) }
    }

    private static let settings: [(key: String, label: LocalizedStringKey)] = [
        ("objects3d", "settings.mapSettings.configuration.3dObjects"), ("terrain3d", "settings.mapSettings.configuration.3dTerrain"),
        ("hdRoads", "settings.mapSettings.configuration.hdRoads"), ("indoorMaps", "settings.mapSettings.configuration.indoorMaps"),
        ("poiLabels", "settings.mapSettings.configuration.poiLabels"), ("roadLabels", "settings.mapSettings.configuration.roadLabels"),
        ("transitLabels", "settings.mapSettings.configuration.transitLabels"), ("placeLabels", "settings.mapSettings.configuration.placeLabels"),
    ]
}

/// `CanvasFeaturePopup.vue`, as a card at the top of the stack: the tapped feature's title and properties.
private struct CanvasFeatureCallout: View {
    let feature: CanvasInspection.Feature
    let close: () -> Void

    var body: some View {
        Section {
            if feature.rows.isEmpty {
                Text("canvases.inspect.noDetails").font(.subheadline).foregroundStyle(.secondary)
            }
            ForEach(feature.rows) { row in
                LabeledContent {
                    switch row.value {
                    case .link(let text, let url): Link(text, destination: url).lineLimit(1)
                    default: Text(verbatim: row.value.text).multilineTextAlignment(.trailing)
                    }
                } label: {
                    Text(verbatim: row.label)
                }
                .font(.subheadline)
            }
        } header: {
            HStack {
                Text(verbatim: feature.title ?? "").font(.headline).foregroundStyle(.primary).textCase(nil)
                Spacer()
                ClearButton(label: "canvases.inspect.close", action: close)
            }
        }
    }
}
