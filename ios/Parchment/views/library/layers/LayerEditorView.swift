import ParchmentKit
import SwiftUI
import UIKit

/// `LayerEditor.vue`: a custom layer made or edited in the sheet, drawn on the map while you work. Nothing is written
/// until Save.
struct LayerEditorView: View {
    @Environment(SheetStore.self) private var sheets
    let route: AppRoute

    private enum Tab: String, CaseIterable { case source, style, options }

    @State private var draft = LayerDraft.new()
    @State private var pristine = LayerDraft.new()
    @State private var loadedId: String?
    @State private var tab = Tab.source
    @State private var previewing = true
    @State private var saving = false
    @State private var importing = false
    @State private var confirmingDiscard = false
    @State private var message: String?
    @State private var pickingIcon = false

    private let layers = LayersStore.shared
    private let preview = LayerPreviewStore.shared
    @Environment(Router.self) private var router

    private var id: String? { if case .layerEditor(let id, _) = route { id } else { nil } }
    /// The canvas the layer is designed for, instead of the library.
    private var canvasId: String? {
        switch route {
        case .layerEditorNew(let canvas, _), .layerEditor(_, let canvas): canvas
        default: nil
        }
    }
    /// Opened from the satellite imagery page to add a source to the stack.
    private var startsAsImagery: Bool { if case .layerEditorNew(_, true) = route { true } else { false } }
    private var existing: UserLayer? { canvasId == nil ? id.flatMap { id in layers.userLayers.first { $0.id == id } } : nil }
    private var canvasLayer: [String: JSONValue]? {
        guard let canvasId, let id, let canvas = CanvasesStore.shared.canvas(canvasId) else { return nil }
        return CanvasStyleLayer.find(id, in: canvas.body)
    }
    private var isEditing: Bool { existing != nil || canvasLayer != nil }
    private var isDirty: Bool { draft != pristine }

    var body: some View {
        Form {
            identity
            if let error = preview.error {
                Label(t("layers.editor.previewFailed", ["error": error]), systemImage: "exclamationmark.triangle")
                    .font(.footnote).foregroundStyle(.red)
            }
            if let message {
                Label(message, systemImage: "exclamationmark.triangle").font(.footnote).foregroundStyle(.red)
            }
            switch tab {
            case .source: LayerSourceForm(draft: $draft, importing: $importing)
            case .style: LayerStyleForm(draft: $draft)
            case .options: options
            }
        }
        .environment(\.defaultMinListRowHeight, 44)
        .safeAreaInset(edge: .top, spacing: 0) {
            HStack(spacing: 8) {
                Picker(selection: $tab) {
                    ForEach(Tab.allCases, id: \.self) { tab in Text(verbatim: t("layers.editor.tabs.\(tab.rawValue)")).tag(tab) }
                } label: {
                    EmptyView()
                }
                .pickerStyle(.segmented)
                previewToggle
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 8)
            .background(.bar)
        }
        .navigationTitle(Text(isEditing ? "layers.editor.editTitle" : draft.type == LayerDraft.imagery ? "layers.editor.newImageryTitle" : "layers.editor.newTitle"))
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(isDirty)
        .toolbar {
            if isDirty {
                ToolbarItem(placement: .topBarLeading) {
                    Button { confirmingDiscard = true } label: { Image(systemName: "chevron.backward") }
                        .accessibilityLabel(Text("general.back"))
                }
            }
            ToolbarItemGroup(placement: .topBarTrailing) {
                if saving {
                    ProgressView()
                } else {
                    Button(role: .confirm, action: save)
                        .accessibilityLabel(Text("general.save"))
                }
            }
            SheetCloseRoom()
        }
        .confirmationDialog(Text("general.unsavedChanges.title"), isPresented: $confirmingDiscard, titleVisibility: .visible) {
            Button("general.unsavedChanges.discard", role: .destructive) { router.back() }
            Button("general.unsavedChanges.keepEditing", role: .cancel) {}
        } message: {
            Text("general.unsavedChanges.description")
        }
        .sheet(isPresented: $importing) {
            LayerStyleImportSheet { candidate in
                let imported = StyleImport.draft(candidate)
                let name = draft.name
                draft = imported
                if !name.isEmpty { draft.name = name }
                tab = .style
            }
        }
        .task(id: existing?.id ?? canvasLayer?["id"]?.stringValue ?? "new") { load() }
        .task(id: PreviewKey(draft: draft, on: previewing)) {
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled else { return }
            preview.show(previewing ? draft : nil, hiding: canvasId == nil ? existing?.layer.configuration?["id"]?.stringValue : nil)
        }
        .onDisappear { if !router.contentStack.contains(route) { preview.clear() } }
        // The fields sit below half height, where the keyboard would cover them on the iPad card.
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in
            sheets.requestContentDetent(.fraction(1))
        }
    }

    /// Beside the tabs rather than in the bar, which on the iPad card has no room left for the title.
    private var previewToggle: some View {
        Button { previewing.toggle() } label: {
            Image(systemName: previewing ? "eye" : "eye.slash").contentTransition(.symbolEffect(.replace)).frame(width: 32, height: 32)
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(Text(previewing ? "layers.editor.previewOn" : "layers.editor.previewOff"))
    }

    private struct PreviewKey: Equatable {
        var draft: LayerDraft
        var on: Bool
    }

    /// The layer list arrives on its own on a cold start, so the row is read again when it appears.
    private func load() {
        let key = (existing?.id ?? canvasLayer.flatMap { $0["id"]?.stringValue }) ?? "new"
        guard loadedId != key else { return }
        loadedId = key
        draft = (existing?.row ?? canvasLayer).map { LayerDraft(layer: $0) } ?? LayerDraft.new()
        if !isEditing && startsAsImagery { draft.type = LayerDraft.imagery }
        pristine = draft
    }

    private var identity: some View {
        Section {
            HStack(spacing: 12) {
                Button { pickingIcon = true } label: {
                    ItemIcon(look: IconLook(icon: draft.icon ?? "Layers3", iconPack: .lucide, color: "cobalt"), size: .sm, variant: .ghost)
                }
                .buttonStyle(.borderless)
                .accessibilityLabel(Text("layers.meta.fields.icon"))
                .sheet(isPresented: $pickingIcon) {
                    NavigationStack {
                        IconPicker(look: Binding(get: { IconLook(icon: draft.icon ?? "Layers3", iconPack: .lucide, color: "cobalt") },
                                                 set: { draft.icon = $0.icon; pickingIcon = false }),
                                   showsColors: false, lucideOnly: true)
                            .navigationTitle(Text("layers.meta.fields.icon"))
                            .navigationBarTitleDisplayMode(.inline)
                            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(role: .close) { pickingIcon = false } } }
                    }
                    .presentationDetents([.medium, .large])
                }
                TextField("layers.editor.namePlaceholder", text: $draft.name)
            }
        }
    }

    @ViewBuilder
    private var options: some View {
        let isImagery = draft.type == LayerDraft.imagery
        Section {
            if canvasId == nil, draft.source.kind == "raster", [LayerDraft.custom, LayerDraft.imagery].contains(draft.type) {
                Toggle(isOn: Binding(get: { isImagery }, set: { draft.type = $0 ? LayerDraft.imagery : LayerDraft.custom })) {
                    Text("layers.editor.options.imagery")
                    Text("layers.editor.options.imageryHint")
                }
            }
            if !isImagery {
                Toggle(isOn: $draft.showInLayerSelector) {
                    Text("layers.meta.fields.showInLayerSelector")
                    Text("layers.editor.options.showInSelectorHint")
                }
                Toggle(isOn: $draft.fadeBasemap) {
                    Text("layers.meta.fields.fadeBasemap")
                    Text("layers.editor.options.fadeBasemapHint")
                }
            }
        }
        Section("layers.meta.fields.engine") {
            ForEach(["mapbox", "maplibre"], id: \.self) { engine in
                Toggle(engine == "mapbox" ? "Mapbox" : "MapLibre",
                       isOn: Binding(get: { draft.engines.contains(engine) }, set: { draft.setEngine(engine, $0) }))
            }
        }
        Section {
            JsonField(value: draft.filter, nullable: true, placeholder: #"["==", ["get", "class"], "park"]"#) { draft.filter = $0 }
        } header: {
            Text("layers.editor.options.filter")
        } footer: {
            Text("layers.editor.options.filterHint")
        }
        Section {
            JsonField(value: .object(["paint": .object(draft.paint), "layout": .object(draft.layout)]), nullable: false) { value in
                draft.paint = value?["paint"]?.objectValue ?? [:]
                draft.layout = value?["layout"]?.objectValue ?? [:]
            }
        } header: {
            Text("layers.editor.options.rawLayer")
        } footer: {
            Text("layers.editor.options.rawLayerHint")
        }
    }

    private func save() {
        message = nil
        if let issue = draft.issues.first {
            tab = issue.onSourceTab ? .source : .options
            message = t("layers.editor.errors.\(issue.message)")
            return
        }
        saving = true
        let fields = draft.withGeneratedIds(seed: id ?? "layer-\(Int(Date().timeIntervalSince1970 * 1000))").layerFields
        Task {
            defer { saving = false }
            let name = fields["name"]?.stringValue ?? ""
            let wasEditing = isEditing
            if await write(fields) {
                pristine = draft
                let key = wasEditing ? "layers.editor.saved" : canvasId != nil ? "layers.editor.addedToCanvas" : "layers.editor.created"
                BannerStore.shared.show(t(key, ["name": name]))
                preview.clear()
                router.back()
                if startsAsImagery { router.push(.satelliteImagery) }
            } else {
                message = String(localized: "layers.editor.saveFailed")
            }
        }
    }
}

extension LayerEditorView {
    /// Into the canvas's stack when one sent us here, else the library.
    fileprivate func write(_ fields: [String: JSONValue]) async -> Bool {
        guard let canvasId else { return await LayerEditsStore.shared.save(fields, editing: existing) }
        let layer = CanvasStyleLayer.make(id: id ?? CanvasBody.newId("cl"), fields: fields)
        return await CanvasesStore.shared.saveStyleLayer(layer, to: canvasId) != .failed
    }
}

/// A JSON value edited as text; invalid JSON says so under the field and isn't applied (`JsonField.vue`).
struct JsonField: View {
    let value: JSONValue?
    var nullable = true
    var placeholder = ""
    let onChange: (JSONValue?) -> Void

    @State private var text = ""
    @State private var invalid = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            TextField(placeholder, text: $text, axis: .vertical)
                .font(.footnote.monospaced())
                .lineLimit(3...12)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .onChange(of: text) { _, next in apply(next) }
            if invalid {
                Text("layers.editor.errors.invalidJson").font(.caption).foregroundStyle(.red)
            }
        }
        .onAppear { text = value.map(LayerDraft.pretty) ?? "" }
    }

    private func apply(_ next: String) {
        if next.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            invalid = !nullable
            if nullable { onChange(nil) }
            return
        }
        guard let parsed = try? JSONValue(data: Data(next.utf8)) else {
            invalid = true
            return
        }
        invalid = false
        if parsed != value { onChange(parsed) }
    }
}
