import ParchmentKit
import SwiftUI

/// `CanvasToolOptions.vue` as one control at the end of the tool bar: a swatch in the armed tool's colour that opens
/// everything about the next mark (route mode, travel time, where it goes, and its style) in a popover.
struct CanvasStyleButton: View {
    let editor: CanvasEditorStore
    @State private var frame: CGRect = .zero

    private var drawing: CanvasDrawingStore { editor.drawing }

    static func applies(to tool: AnnotationTool?) -> Bool {
        guard let tool else { return false }
        return !CanvasDrawStyle.options(CanvasTool(tool)).isEmpty || [.route, .isochrone].contains(tool)
    }

    var body: some View {
        Button(action: show) {
            ZStack {
                if drawing.pending {
                    ProgressView().controlSize(.small)
                } else {
                    Circle()
                        .fill(Self.swatch(drawing.color))
                        .overlay(Circle().strokeBorder(.white.opacity(0.9), lineWidth: 2))
                        .shadow(color: .black.opacity(0.15), radius: 1)
                        .frame(width: 24, height: 24)
                }
            }
            .frame(width: CanvasToolbar.buttonWidth, height: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("general.style"))
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame = $0 }
    }

    private func show() {
        guard let tool = drawing.drawing else { return }
        TopPopover.present(CanvasToolStyleList(editor: editor, tool: tool), from: frame, size: CGSize(width: 340, height: 480))
    }

    static func swatch(_ color: String) -> Color {
        Color(uiColor: UIColor(css: CSSColor(ThemeColor.hex(color)) ?? CSSColor("#3b82f6")!))
    }
}

/// The next mark's settings, as a popover over the map.
private struct CanvasToolStyleList: View {
    let editor: CanvasEditorStore
    let tool: AnnotationTool

    private var drawing: CanvasDrawingStore { editor.drawing }

    var body: some View {
        let style = drawing.style(tool)
        let preview = CanvasAnnotation(style.merging(["tool": .string(tool.rawValue)]) { $1 })
        NavigationStack {
            GroupedForm {
                if tool == .route { routeMode }
                if tool == .isochrone { isochrone }
                if !editor.body.groups.isEmpty { destination }
                CanvasStyleRows(tool: CanvasTool(tool), style: AnnotationStyle.resolve(preview), color: drawing.color,
                                icon: AnnotationStyle.glyph(preview)) { option, value in
                    drawing.setStyle(option, value, for: tool)
                }
            }
            .environment(\.defaultMinListRowHeight, 44)
            .navigationTitle(Text(t("canvases.toolbar.tools.\(tool.rawValue)")))
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private var routeMode: some View {
        Section {
            Picker("directions.modes.walking", selection: Binding(get: { drawing.routeMode }, set: { drawing.setRouteMode($0) })) {
                ForEach(CanvasRouteModes.all, id: \.self) { mode in
                    Image(systemName: CanvasRouteModes.symbol(mode)).accessibilityLabel(Text(t("directions.modes.\(mode)"))).tag(mode)
                }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
        }
    }

    private static let isochroneModes: [(IsochroneMode, String, LocalizedStringKey)] = [
        (.walk, "figure.walk", "isochrone.modeWalk"), (.bike, "bicycle", "isochrone.modeBike"),
        (.car, "car", "isochrone.modeCar"), (.transit, "tram", "isochrone.modeTransit"),
    ]

    private var isochrone: some View {
        Section {
            Picker("isochrone.modeWalk", selection: Binding(get: { drawing.isochroneMode }, set: { drawing.setIsochrone(mode: $0) })) {
                ForEach(Self.isochroneModes, id: \.0) { mode, symbol, label in
                    Image(systemName: symbol).accessibilityLabel(Text(label)).tag(mode)
                }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            Picker(selection: Binding(get: { drawing.isochroneMinutes }, set: { drawing.setIsochrone(minutes: $0) })) {
                ForEach(Array(stride(from: Isochrone.minMinutes, through: Isochrone.maxMinutes(for: drawing.isochroneMode), by: Isochrone.minuteStep)),
                        id: \.self) { minutes in
                    Text(verbatim: t("isochrone.minutes", ["count": minutes], count: minutes)).tag(minutes)
                }
            } label: {
                Text(t("canvases.toolbar.tools.isochrone"))
            }
        }
    }

    /// `canvases.groups.destination`: the canvas or a group, indented by depth; choosing one selects it.
    private var destination: some View {
        Section {
            Picker("canvases.groups.destination", selection: Binding(get: { editor.destination ?? "" },
                                                                    set: { editor.select($0.isEmpty ? nil : $0) })) {
                Text("canvases.groups.canvas").tag("")
                ForEach(CanvasStack.groupOptions(editor.entries), id: \.id) { option in
                    Text(verbatim: String(repeating: "    ", count: option.depth) + option.name).tag(option.id)
                }
            }
        }
    }
}
