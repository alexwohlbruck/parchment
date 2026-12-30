import ParchmentKit
import SwiftUI

/// `CanvasDataLayerSettings.vue`: how a data layer draws (draw as, colour, size, opacity, label, filter, clusters
/// and zoom range). Changes apply live; a remote layer's properties are read from its link first.
struct CanvasDataLayerSettings: View {
    let editor: CanvasEditorStore
    let id: String

    @State private var remote: [JSONValue]?
    @State private var showsMore = false

    var body: some View {
        if let layer = editor.body.layers.first(where: { $0.id == id }) {
            form(layer)
                .navigationTitle(Text("canvases.dataSettings.title"))
                .navigationBarTitleDisplayMode(.inline)
                .task(id: layer.url) { await loadRemote(layer) }
        }
    }

    private func features(_ layer: CanvasLayer) -> [JSONValue] { layer.url?.nilIfEmpty != nil ? remote ?? [] : layer.features }

    private func form(_ layer: CanvasLayer) -> some View {
        let features = features(layer)
        let style = layer.style ?? DataStyleBuilders.defaultStyle(layer.render)
        let profiles = PropertyProfile.profiles(features)
        let numeric = profiles.filter { $0.numeric && $0.max > $0.min }
        let set: ([String: JSONValue]) -> Void = { editor.setDataStyle(id, $0) }
        func setting(_ key: String, _ value: JSONValue?) {
            var next = style
            next[key] = value
            set(next)
        }
        let colorBy = style["colorBy"]
        let mode = colorBy?["kind"]?.stringValue ?? "simple"
        return GroupedForm {
            if layer.url?.nilIfEmpty != nil, remote == nil {
                Section { Label("canvases.dataSettings.loading", systemImage: "arrow.down.circle") }
            }
            Section {
                Picker("canvases.dataSettings.render", selection: Binding(get: { layer.render }, set: { editor.setRender(id, $0) })) {
                    ForEach(DataStyleBuilders.allowedRenders(DataStyleBuilders.countGeometries(features)), id: \.self) { render in
                        Text(t("canvases.layers.renders.\(render)")).tag(render)
                    }
                }
            }
            Section("canvases.dataSettings.color") {
                if layer.render == "heatmap" {
                    Picker("canvases.dataSettings.ramp", selection: Binding(get: { style["heatmapRamp"]?.stringValue ?? "default" },
                                                                          set: { setting("heatmapRamp", .string($0)) })) {
                        ForEach(ColorRamps.heatmap, id: \.id) { ramp in
                            Label {
                                Text(t("canvases.dataSettings.ramps.\(ramp.id)"))
                            } icon: {
                                Image(uiImage: Self.rampImage(ramp.stops))
                            }
                            .tag(ramp.id)
                        }
                    }
                } else {
                    Picker("canvases.dataSettings.color", selection: Binding(get: { mode }, set: { next in
                        switch next {
                        case "category":
                            let property = DataStyleBuilders.pickCategory(profiles, features.count)?.name ?? profiles.first?.name
                            setting("colorBy", property.map { DataStyleBuilders.categoryColorBy(features, $0, previous: colorBy) })
                        case "value":
                            let property = DataStyleBuilders.pickMeasure(profiles, features.count)?.name ?? numeric.first?.name
                            setting("colorBy", property.map { DataStyleBuilders.valueColorBy(features, $0) })
                        default:
                            setting("colorBy", nil)
                        }
                    })) {
                        Text("canvases.dataSettings.colorModes.simple").tag("simple")
                        if !profiles.isEmpty { Text("canvases.dataSettings.colorModes.category").tag("category") }
                        if !numeric.isEmpty { Text("canvases.dataSettings.colorModes.value").tag("value") }
                    }
                    .pickerStyle(.segmented)
                    switch mode {
                    case "category": categoryRows(colorBy!, features: features, profiles: profiles, set: { setting("colorBy", $0) })
                    case "value": valueRows(colorBy!, features: features, numeric: numeric, set: { setting("colorBy", $0) })
                    default:
                        CanvasPaletteRow(selection: style["color"]?.stringValue ?? "#2563eb") { setting("color", .string(ThemeColor.hex($0))) }
                    }
                }
            }
            Section {
                slider(t("canvases.dataSettings.size.\(layer.render)"), value: style["size"]?.numberValue ?? 6,
                       range: layer.render == "heatmap" ? 5...80 : 0.5...30, step: 0.5) { setting("size", .number($0)) }
                if layer.render == "points", !numeric.isEmpty {
                    Picker("canvases.dataSettings.sizeBy", selection: Binding(get: { style["sizeBy"]?["property"]?.stringValue ?? "" }, set: { property in
                        setting("sizeBy", property.isEmpty ? nil : DataStyleBuilders.sizeBy(features, property))
                    })) {
                        Text("canvases.dataSettings.sameSize").tag("")
                        ForEach(numeric, id: \.name) { Text(verbatim: CanvasInspection.label($0.name)).tag($0.name) }
                    }
                    if var sizeBy = style["sizeBy"]?.objectValue {
                        let range = sizeBy["range"]?.arrayValue?.compactMap(\.numberValue) ?? DataStyleBuilders.defaultSizeRange
                        slider(t("canvases.dataSettings.sizeRange"), value: range.last ?? 24, range: 6...40, step: 1) {
                            sizeBy["range"] = [.number(range.first ?? 4), .number($0)]
                            setting("sizeBy", .object(sizeBy))
                        }
                    }
                }
                slider(t("canvases.dataSettings.opacity"), value: (style["opacity"]?.numberValue ?? 0.9) * 100, range: 0...100, step: 5, percent: true) {
                    setting("opacity", .number($0 / 100))
                }
                if layer.render != "heatmap" {
                    Picker("canvases.dataSettings.label", selection: Binding(get: { style["labelProperty"]?.stringValue ?? "" },
                                                                           set: { setting("labelProperty", $0.isEmpty ? nil : .string($0)) })) {
                        Text("general.none").tag("")
                        ForEach(profiles.filter { !$0.numeric }, id: \.name) { Text(verbatim: CanvasInspection.label($0.name)).tag($0.name) }
                    }
                }
            }
            Section {
                DisclosureGroup("canvases.dataSettings.more", isExpanded: $showsMore) {
                    filterRows(style["filter"], profiles: profiles, numeric: numeric) { setting("filter", $0) }
                    if layer.render == "points" {
                        Toggle("canvases.dataSettings.cluster", isOn: Binding(get: { style["cluster"]?.boolValue ?? false },
                                                                              set: { setting("cluster", $0 ? true : nil) }))
                    }
                    zoomRows(style) { key, value in setting(key, value) }
                }
            }
        }
        .environment(\.defaultMinListRowHeight, 44)
    }

    @ViewBuilder
    private func categoryRows(_ colorBy: JSONValue, features: [JSONValue], profiles: [PropertyProfile], set: @escaping (JSONValue) -> Void) -> some View {
        Picker("canvases.dataSettings.colorBy", selection: Binding(get: { colorBy["property"]?.stringValue ?? "" },
                                                                 set: { set(DataStyleBuilders.categoryColorBy(features, $0, previous: colorBy)) })) {
            ForEach(profiles, id: \.name) { Text(verbatim: CanvasInspection.label($0.name)).tag($0.name) }
        }
        ForEach(Array((colorBy["categories"]?.arrayValue ?? []).enumerated()), id: \.offset) { index, category in
            swatchRow(category["color"]?.stringValue ?? "#888888", label: category["value"]?.stringValue?.nilIfEmpty ?? t("canvases.dataSettings.noValue")) { color in
                var object = colorBy.objectValue ?? [:]
                var categories = object["categories"]?.arrayValue ?? []
                guard var item = categories[index].objectValue else { return }
                item["color"] = .string(color)
                categories[index] = .object(item)
                object["categories"] = .array(categories)
                set(.object(object))
            }
        }
        if colorBy["hasOther"]?.boolValue == true {
            swatchRow(colorBy["otherColor"]?.stringValue ?? DataStyleBuilders.otherColor, label: t("canvases.dataSettings.other")) { color in
                var object = colorBy.objectValue ?? [:]
                object["otherColor"] = .string(color)
                set(.object(object))
            }
        }
    }

    @ViewBuilder
    private func valueRows(_ colorBy: JSONValue, features: [JSONValue], numeric: [PropertyProfile], set: @escaping (JSONValue) -> Void) -> some View {
        let property = colorBy["property"]?.stringValue ?? ""
        let ramp = colorBy["ramp"]?.stringValue ?? ValueRamps.defaultRamp
        let method = colorBy["method"]?.stringValue ?? "quantile"
        let classes = max(1, (colorBy["breaks"]?.arrayValue?.count ?? 6) - 1)
        let rebuild: (String, String, String, Int) -> Void = { set(DataStyleBuilders.valueColorBy(features, $0, ramp: $1, method: $2, classes: $3)) }
        Picker("canvases.dataSettings.colorBy", selection: Binding(get: { property }, set: { rebuild($0, ramp, method, classes) })) {
            ForEach(numeric, id: \.name) { Text(verbatim: CanvasInspection.label($0.name)).tag($0.name) }
        }
        Picker("canvases.dataSettings.ramp", selection: Binding(get: { ramp }, set: { rebuild(property, $0, method, classes) })) {
            ForEach(ValueRamps.all, id: \.id) { item in
                Label {
                    Text(t("canvases.dataSettings.ramps.\(item.id)"))
                } icon: {
                    Image(uiImage: Self.rampImage(ValueRamps.sample(item, 7)))
                }
                .tag(item.id)
            }
        }
        Stepper(value: Binding(get: { classes }, set: { rebuild(property, ramp, method, $0) }), in: DataStyleBuilders.classRange) {
            LabeledContent("canvases.dataSettings.classes") { Text(verbatim: "\(classes)") }
        }
        Picker("canvases.dataSettings.method", selection: Binding(get: { method }, set: { rebuild(property, ramp, $0, classes) })) {
            ForEach(["quantile", "equal", "jenks"], id: \.self) { Text(t("canvases.dataSettings.methods.\($0)")).tag($0) }
        }
        let labels = DataLegend.classLabels(colorBy["breaks"]?.arrayValue?.compactMap(\.numberValue) ?? [])
        ForEach(Array((colorBy["colors"]?.arrayValue ?? []).enumerated()), id: \.offset) { index, color in
            HStack(spacing: 10) {
                RoundedRectangle(cornerRadius: 3).fill(Self.color(color.stringValue ?? "#888888")).frame(width: 16, height: 16)
                Text(verbatim: labels.indices.contains(index) ? labels[index] : "").font(.subheadline).monospacedDigit()
            }
        }
    }

    @ViewBuilder
    private func filterRows(_ filter: JSONValue?, profiles: [PropertyProfile], numeric: [PropertyProfile], set: @escaping (JSONValue?) -> Void) -> some View {
        let property = filter?["property"]?.stringValue ?? ""
        Picker("canvases.dataSettings.filter", selection: Binding(get: { property }, set: { name in
            guard !name.isEmpty, let profile = profiles.first(where: { $0.name == name }) else { return set(nil) }
            set(profile.numeric && profile.max > profile.min
                ? ["kind": "range", "property": .string(name), "min": .number(profile.min), "max": .number(profile.max)]
                : ["kind": "category", "property": .string(name), "mode": "exclude", "values": []])
        })) {
            Text("canvases.dataSettings.filterAll").tag("")
            ForEach(profiles, id: \.name) { Text(verbatim: CanvasInspection.label($0.name)).tag($0.name) }
        }
        if let filter, filter["kind"]?.stringValue == "range", let profile = numeric.first(where: { $0.name == property }) {
            Text("canvases.dataSettings.filterRange").font(.subheadline).foregroundStyle(.secondary)
            ForEach(["min", "max"], id: \.self) { bound in
                LabeledContent(t(bound == "min" ? "canvases.dataSettings.filterMin" : "canvases.dataSettings.filterMax")) {
                    TextField("", value: Binding(get: { filter[bound]?.numberValue ?? (bound == "min" ? profile.min : profile.max) }, set: { value in
                        var object = filter.objectValue ?? [:]
                        object[bound] = .number(value)
                        set(.object(object))
                    }), format: .number)
                    .keyboardType(.decimalPad)
                    .multilineTextAlignment(.trailing)
                }
            }
        } else if let filter, let profile = profiles.first(where: { $0.name == property }) {
            let hidden = Set(filter["values"]?.arrayValue?.compactMap(\.stringValue) ?? [])
            Button("canvases.dataSettings.showAll") {
                var object = filter.objectValue ?? [:]
                object["values"] = []
                set(.object(object))
            }
            .disabled(hidden.isEmpty)
            ForEach(profile.values.prefix(30), id: \.value) { item in
                Toggle(isOn: Binding(get: { !hidden.contains(item.value) }, set: { shown in
                    var object = filter.objectValue ?? [:]
                    var values = hidden
                    if shown { values.remove(item.value) } else { values.insert(item.value) }
                    object["mode"] = "exclude"
                    object["values"] = .array(values.sorted().map(JSONValue.string))
                    set(.object(object))
                })) {
                    Text(verbatim: item.value.isEmpty ? t("canvases.dataSettings.noValue") : item.value)
                }
            }
        }
    }

    @ViewBuilder
    private func zoomRows(_ style: [String: JSONValue], set: @escaping (String, JSONValue?) -> Void) -> some View {
        let low = style["minZoom"]?.numberValue ?? 0, high = style["maxZoom"]?.numberValue ?? 24
        VStack(alignment: .leading) {
            LabeledContent("canvases.dataSettings.zoom") { Text(verbatim: "\(Int(low)) – \(Int(high))").monospacedDigit() }
            Slider(value: Binding(get: { low }, set: { set("minZoom", $0 <= 0 ? nil : .number(min($0, high))) }), in: 0...24, step: 1)
            Slider(value: Binding(get: { high }, set: { set("maxZoom", $0 >= 24 ? nil : .number(max($0, low))) }), in: 0...24, step: 1)
        }
    }

    private func slider(_ title: String, value: Double, range: ClosedRange<Double>, step: Double, percent: Bool = false,
                        set: @escaping (Double) -> Void) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            LabeledContent(title) {
                Text(verbatim: percent ? "\(Int(value.rounded()))%" : value.formatted(.number.precision(.fractionLength(0...1)))).monospacedDigit()
            }
            Slider(value: Binding(get: { value }, set: set), in: range, step: step)
        }
    }

    private func swatchRow(_ color: String, label: String, set: @escaping (String) -> Void) -> some View {
        ColorPicker(selection: Binding(get: { Self.color(color) }, set: { set(UIColor($0).hexString) }), supportsOpacity: false) {
            Text(verbatim: label)
        }
    }

    private static func color(_ css: String) -> Color { Color(uiColor: UIColor(css: CSSColor(css) ?? CSSColor("#888888")!)) }

    private static func rampImage(_ colors: [String]) -> UIImage {
        let width = 42 / CGFloat(max(colors.count, 1))
        return UIGraphicsImageRenderer(size: CGSize(width: 42, height: 12)).image { _ in
            for (index, color) in colors.enumerated() {
                UIColor(css: CSSColor(color)!).setFill()
                UIRectFill(CGRect(x: CGFloat(index) * width, y: 0, width: width, height: 12))
            }
        }.withRenderingMode(.alwaysOriginal)
    }

    private func loadRemote(_ layer: CanvasLayer) async {
        guard let link = layer.url?.nilIfEmpty, let url = URL(string: link) else { return }
        guard let (data, _) = try? await URLSession.shared.data(from: url) else { return remote = [] }
        remote = await Task.detached { (try? JSONDecoder().decode(JSONValue.self, from: data))?["features"]?.arrayValue ?? [] }.value
    }
}

/// `CanvasAttributeTable.vue`: a data layer's features. On a phone a list whose rows expand to their properties;
/// with room, a real table. Picking one frames it.
struct CanvasAttributeTable: View {
    let editor: CanvasEditorStore
    let id: String

    @State private var query = ""
    @State private var expanded: Int?
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        if let layer = editor.body.layers.first(where: { $0.id == id }) {
            let features = layer.features
            let columns = AttributeTable.columns(features)
            let rows = AttributeTable.rows(features, columns, query: query, yes: t("canvases.inspect.yes"), no: t("canvases.inspect.no"))
            Group {
                if sizeClass == .regular {
                    Table(rows) {
                        TableColumnForEach(columns, id: \.key) { column in
                            TableColumn(column.label) { (row: AttributeTable.Row) in
                                Text(verbatim: row.cells[columns.firstIndex(of: column) ?? 0] ?? "").lineLimit(1)
                                    .contentShape(.rect)
                                    .onTapGesture { editor.pick(feature: features[row.index]) }
                            }
                        }
                    }
                } else {
                    List {
                        Section {
                            if rows.isEmpty { Text("canvases.table.empty").foregroundStyle(.secondary) }
                            ForEach(rows) { row in
                                DisclosureGroup(isExpanded: Binding(get: { expanded == row.index }, set: { open in
                                    expanded = open ? row.index : nil
                                    if open { editor.pick(feature: features[row.index]) }
                                })) {
                                    ForEach(Array(columns.enumerated()), id: \.offset) { index, column in
                                        if let value = row.cells[index] {
                                            LabeledContent(column.label) { Text(verbatim: value).multilineTextAlignment(.trailing) }.font(.subheadline)
                                        }
                                    }
                                } label: {
                                    Text(verbatim: title(row, columns: columns, feature: features[row.index])).lineLimit(1)
                                }
                            }
                        } header: {
                            Text(verbatim: query.isEmpty
                                 ? t("canvases.table.count", ["count": features.count], count: features.count)
                                 : t("canvases.table.matching", ["count": rows.count, "total": features.count]))
                        }
                    }
                    .environment(\.defaultMinListRowHeight, 44)
                }
            }
            .searchable(text: $query, prompt: Text("canvases.table.search"))
            .navigationTitle(Text(verbatim: CanvasLayerNames.name(layer)))
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    /// The label property, else the first text property.
    private func title(_ row: AttributeTable.Row, columns: [AttributeTable.Column], feature: JSONValue) -> String {
        let label = editor.body.layers.first { $0.id == id }?.style?["labelProperty"]?.stringValue
        if let label, let value = feature["properties"]?[label]?.stringValue?.nilIfEmpty { return value }
        let properties = feature["properties"]?.objectValue ?? [:]
        for key in ["name", "title", "label"] { if let text = properties[key]?.stringValue?.nilIfEmpty { return text } }
        for column in columns { if let text = properties[column.key]?.stringValue?.nilIfEmpty, Double(text) == nil { return text } }
        return row.cells.compactMap { $0 }.first ?? "#\(row.index + 1)"
    }
}
