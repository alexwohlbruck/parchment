import SwiftUI

/// A selected mark's page (`CanvasAnnotationRow.vue`, expanded): its name or words, measurements, colour, style and
/// label. Changes apply at once; going back deselects it.
struct CanvasMarkPage: View {
    let editor: CanvasEditorStore
    let id: String

    @State private var name = ""
    @FocusState private var nameFocused: Bool
    private let app = AppStore.shared

    var body: some View {
        if let mark = editor.annotation(id) {
            form(mark)
                .navigationTitle(Text(verbatim: title(mark)))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItemGroup(placement: .topBarTrailing) {
                        Button { editor.zoom(to: id) } label: { Label("canvases.annotations.zoomTo", systemImage: "scope") }
                        Menu {
                            Button("canvases.annotations.remove", systemImage: "trash", role: .destructive) { editor.remove(id) }
                        } label: {
                            Label("general.more", systemImage: "ellipsis")
                        }
                    }
                }
                .onAppear {
                    name = mark.label ?? ""
                    if editor.focusesName {
                        editor.focusesName = false
                        nameFocused = true
                    }
                }
                .onChange(of: id) { name = editor.annotation(id)?.label ?? "" }
                .onChange(of: nameFocused) { _, focused in
                    editor.textFocused = focused
                    if !focused { commitName(mark) }
                }
                .onDisappear {
                    editor.textFocused = false
                    if nameFocused { commitName(mark) }
                }
        }
    }

    private func title(_ mark: CanvasAnnotation) -> String {
        mark.label?.nilIfEmpty ?? t("canvases.toolbar.tools.\(mark.tool.rawValue)")
    }

    private func form(_ mark: CanvasAnnotation) -> some View {
        let style = AnnotationStyle.resolve(mark)
        let color = mark.color ?? (mark.tool == .note ? AnnotationStyle.defaultNoteColor : AnnotationStyle.defaultColor)
        return Form {
            Section {
                if mark.tool.isText {
                    TextField("canvases.annotations.text", text: $name, prompt: Text(mark.tool == .note ? "canvases.annotations.notePlaceholder" : "canvases.annotations.textPlaceholder"),
                              axis: .vertical)
                        .focused($nameFocused)
                        .lineLimit(1...6)
                } else {
                    TextField("canvases.annotations.name", text: $name, prompt: Text("canvases.annotations.labelPlaceholder"))
                        .focused($nameFocused)
                        .submitLabel(.done)
                        .onSubmit { commitName(mark) }
                }
            } header: {
                Text(mark.tool.isText ? "canvases.annotations.text" : "canvases.annotations.name")
            }
            let metrics = AnnotationMetrics.metrics(mark)
            if !metrics.isEmpty || mark.tool == .route {
                Section {
                    if mark.tool == .route, let mode = mark.routedMode {
                        Label(LocalizedStringKey(stringLiteral: "directions.modes.\(mode)"), systemImage: CanvasRouteModes.symbol(mode))
                    }
                    ForEach(metrics, id: \.key) { metric in
                        LabeledContent(LocalizedStringKey(stringLiteral: "canvases.annotations.metrics.\(metric.key)")) {
                            Text(verbatim: AnnotationMetrics.format(metric.measurement, app.unitSystem)).monospacedDigit()
                        }
                    }
                }
            }
            CanvasStyleRows(tool: CanvasTool(mark.tool), style: style, color: color, icon: AnnotationStyle.glyph(mark)) { option, value in
                editor.setStyle(id, option.rawValue, value)
            }
            if !mark.tool.isText, mark.label?.nilIfEmpty != nil {
                Section {
                    Toggle("canvases.annotations.showLabel", isOn: Binding(get: { mark.labelVisible != false },
                                                                           set: { editor.setStyle(id, "labelVisible", .bool($0)) }))
                    if mark.labelVisible != false {
                        Picker("canvases.annotations.labelPosition", selection: Binding(
                            get: { mark.labelPosition ?? AnnotationStyle.defaultLabelPosition },
                            set: { editor.setStyle(id, "labelPosition", .string($0)) })) {
                            ForEach(["top", "bottom", "left", "right", "center"], id: \.self) { position in
                                Text(LocalizedStringKey(stringLiteral: "canvases.annotations.positions.\(position)")).tag(position)
                            }
                        }
                    }
                }
            }
        }
        .environment(\.defaultMinListRowHeight, 44)
    }

    /// Commits on Return or when focus leaves; emptied words remove a text mark.
    private func commitName(_ mark: CanvasAnnotation) {
        guard name != (mark.label ?? "") else { return }
        if mark.tool.isText, name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            editor.remove(id)
        } else {
            editor.rename(id, name)
        }
    }
}
