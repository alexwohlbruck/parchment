import ParchmentKit
import SwiftUI

/// `LayerEditor.vue`: a custom layer made or edited in the sheet, drawn on the map while you work. Nothing is written
/// until Save.
struct LayerEditorView: View {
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
    private let router = Router.shared

    private var id: String? { if case .layerEditor(let id) = route { id } else { nil } }
    private var existing: UserLayer? { id.flatMap { id in layers.userLayers.first { $0.id == id } } }
    private var isDirty: Bool { draft != pristine }

    var body: some View {
        Form {
            identity
            if let error = preview.error {
                Text(verbatim: t("layers.editor.previewFailed", ["error": error])).font(.footnote).foregroundStyle(.red)
            }
            if let message {
                Text(verbatim: message).font(.footnote).foregroundStyle(.red)
            }
            switch tab {
            case .source: LayerSourceForm(draft: $draft, importing: $importing)
            case .style: LayerStyleForm(draft: $draft)
            case .options: options
            }
        }
        .environment(\.defaultMinListRowHeight, 44)
        .safeAreaInset(edge: .top, spacing: 0) {
            Picker(selection: $tab) {
                ForEach(Tab.allCases, id: \.self) { tab in Text(verbatim: t("layers.editor.tabs.\(tab.rawValue)")).tag(tab) }
            } label: {
                EmptyView()
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 20)
            .padding(.vertical, 8)
            .background(.bar)
        }
        .navigationTitle(Text(existing != nil ? "layers.editor.editTitle" : draft.type == LayerDraft.imagery ? "layers.editor.newImageryTitle" : "layers.editor.newTitle"))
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
                Button { previewing.toggle() } label: {
                    Image(systemName: previewing ? "eye" : "eye.slash")
                }
                .accessibilityLabel(Text(previewing ? "layers.editor.previewOn" : "layers.editor.previewOff"))
                if saving {
                    ProgressView()
                } else {
                    Button("general.save", action: save).buttonStyle(.borderedProminent)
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
        .task(id: existing?.id ?? "new") { load() }
        .task(id: PreviewKey(draft: draft, on: previewing)) {
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled else { return }
            preview.show(previewing ? draft : nil)
        }
        .onDisappear { if !router.contentStack.contains(route) { preview.clear() } }
    }

    private struct PreviewKey: Equatable {
        var draft: LayerDraft
        var on: Bool
    }

    /// The layer list arrives on its own on a cold start, so the row is read again when it appears.
    private func load() {
        let key = existing?.id ?? "new"
        guard loadedId != key else { return }
        loadedId = key
        draft = existing.map { LayerDraft(layer: $0.row) } ?? LayerDraft.new()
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
            if draft.source.kind == "raster", [LayerDraft.custom, LayerDraft.imagery].contains(draft.type) {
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
            if await LayerEditsStore.shared.save(fields, editing: existing) {
                pristine = draft
                BannerStore.shared.show(t(existing != nil ? "layers.editor.saved" : "layers.editor.created", ["name": name]))
                preview.clear()
                router.back()
            } else {
                message = String(localized: "layers.editor.saveFailed")
            }
        }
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
