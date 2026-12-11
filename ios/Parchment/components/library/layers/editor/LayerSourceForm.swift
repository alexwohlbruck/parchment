import SwiftUI

/// `SourceForm.vue`: where the layer's data comes from. The source type comes first because it decides everything
/// downstream: the layer types that can draw it, the source layer, how it's addressed.
struct LayerSourceForm: View {
    @Binding var draft: LayerDraft
    @Binding var importing: Bool

    private static let symbols = ["raster": "photo", "raster-dem": "mountain.2", "vector": "square.on.circle", "geojson": "curlybraces",
                                  "image": "photo.artframe"]

    private var source: LayerDraft.Source { draft.source }

    var body: some View {
        Section {
            Picker(selection: Binding(get: { source.kind }, set: { draft.setSourceKind($0) })) {
                ForEach(StyleCatalogue.shared.sourceKinds, id: \.self) { kind in
                    Label(LocalizedStringKey("layers.editor.source.kinds.\(kind)"), systemImage: Self.symbols[kind] ?? "square").tag(kind)
                }
            } label: {
                Text("layers.editor.source.type")
            }
            .pickerStyle(.navigationLink)
            let modes = LayerDraft.modes(source.kind)
            if modes.count > 1 {
                Picker(selection: $draft.source.mode) {
                    ForEach(modes, id: \.self) { mode in Text(LocalizedStringKey("layers.editor.source.modes.\(mode)")).tag(mode) }
                } label: {
                    Text("layers.editor.source.address")
                }
            }
        } footer: {
            Text(LocalizedStringKey("layers.editor.source.hints.\(source.kind)"))
        }
        address
        extras
        let kinds = StyleCatalogue.shared.layerKinds(for: source.kind)
        if kinds.count > 1 {
            Section {
                Picker(selection: $draft.kind) {
                    ForEach(kinds, id: \.self) { kind in Text(LocalizedStringKey("layers.meta.fields.type.values.\(kind)")).tag(kind) }
                } label: {
                    Text("layers.editor.layerType")
                }
            }
        }
        Section {
            Button("layers.editor.import.trigger", systemImage: "square.and.arrow.down") { importing = true }
        } footer: {
            Text("layers.editor.import.prompt")
        }
    }

    @ViewBuilder
    private var address: some View {
        if source.kind != "image", source.mode == "tiles" {
            Section("layers.editor.source.tiles") {
                ForEach(source.tiles.indices, id: \.self) { index in
                    HStack {
                        urlField(LocalizedStringKey("https://example.com/{z}/{x}/{y}.png"), $draft.source.tiles[index])
                        if source.tiles.count > 1 {
                            Button(role: .destructive) {
                                draft.source.tiles.remove(at: index)
                            } label: {
                                Image(systemName: "minus.circle.fill")
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel(Text("general.remove"))
                        }
                    }
                }
                Button("layers.editor.source.addTile", systemImage: "plus") { draft.source.tiles.append("") }
            }
        } else if source.mode == "inline" {
            Section("layers.editor.source.geojsonData") {
                TextField(#"{ "type": "FeatureCollection", "features": [] }"#,
                          text: Binding(get: { source.data }, set: { draft.setGeoJson($0) }), axis: .vertical)
                    .font(.footnote.monospaced())
                    .lineLimit(6...14)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
            }
        } else {
            Section(LocalizedStringKey("layers.editor.source.urlLabel.\(source.kind)")) {
                urlField(LocalizedStringKey("layers.editor.source.urlPlaceholder.\(source.kind)"), $draft.source.url)
            }
        }
    }

    @ViewBuilder
    private var extras: some View {
        Section {
            if source.kind == "raster" {
                Picker("layers.editor.source.tileSize", selection: Binding(get: { source.tileSize ?? 256 }, set: { draft.source.tileSize = $0 })) {
                    Text(verbatim: "256").tag(256.0)
                    Text(verbatim: "512").tag(512.0)
                }
            }
            if source.kind == "raster-dem" {
                Picker("layers.editor.source.encoding", selection: Binding(get: { source.encoding ?? "mapbox" }, set: { draft.source.encoding = $0 })) {
                    Text(verbatim: "Mapbox").tag("mapbox")
                    Text(verbatim: "Terrarium").tag("terrarium")
                }
            }
            if source.kind == "geojson" {
                Toggle(isOn: Binding(get: { source.cluster == true }, set: { draft.source.cluster = $0 ? true : nil })) {
                    Text("layers.editor.source.cluster")
                    Text("layers.editor.source.clusterHint")
                }
            }
            if source.kind == "vector" {
                LabeledContent("layers.editor.source.sourceLayer") {
                    TextField("layers.editor.source.sourceLayerPlaceholder", text: $draft.sourceLayer)
                        .multilineTextAlignment(.trailing)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                }
            }
            LabeledContent("layers.editor.source.zoomRange") {
                HStack(spacing: 6) {
                    zoomField($draft.source.minzoom, placeholder: "0")
                    Text(verbatim: "–").foregroundStyle(.secondary)
                    zoomField($draft.source.maxzoom, placeholder: "24")
                }
            }
            LabeledContent("layers.editor.source.attribution") {
                TextField("layers.editor.source.attributionPlaceholder",
                          text: Binding(get: { source.attribution ?? "" }, set: { draft.source.attribution = $0.isEmpty ? nil : $0 }))
                    .multilineTextAlignment(.trailing)
            }
        }
    }

    private func urlField(_ placeholder: LocalizedStringKey, _ text: Binding<String>) -> some View {
        TextField(placeholder, text: text)
            .font(.footnote.monospaced())
            .keyboardType(.URL)
            .autocorrectionDisabled()
            .textInputAutocapitalization(.never)
    }

    private func zoomField(_ value: Binding<Double?>, placeholder: String) -> some View {
        TextField(placeholder, text: Binding(
            get: { value.wrappedValue.map { $0.formatted(.number.grouping(.never)) } ?? "" },
            set: { text in value.wrappedValue = Double(text).map { min(24, max(0, $0)) } }
        ))
        .keyboardType(.decimalPad)
        .multilineTextAlignment(.center)
        .frame(width: 44)
    }
}
