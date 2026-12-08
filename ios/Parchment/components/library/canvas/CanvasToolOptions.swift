import SwiftUI

/// `CanvasToolOptions.vue`: the armed tool's settings for the next mark in a small glass capsule (colour, the
/// route's mode, travel time's mode and minutes, the full style list) and where new marks go.
struct CanvasToolOptions: View {
    let editor: CanvasEditorStore
    @State private var frame: CGRect = .zero

    private var drawing: CanvasDrawingStore { editor.drawing }

    var body: some View {
        HStack(spacing: 4) {
            if let tool = drawing.drawing {
                if CanvasDrawStyle.has(CanvasTool(tool), .color) {
                    Button { showStyle() } label: {
                        Circle()
                            .fill(swatch(drawing.color))
                            .overlay(Circle().strokeBorder(.white.opacity(0.9), lineWidth: 2))
                            .frame(width: 22, height: 22)
                            .frame(width: 36, height: 36)
                            .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("canvases.annotations.color"))
                }
                if tool == .route { routeModes }
                if tool == .isochrone { isochrone }
                if drawing.pending { ProgressView().controlSize(.small).frame(width: 28) }
                if CanvasDrawStyle.options(CanvasTool(tool)).count > 1 {
                    Button { showStyle() } label: {
                        Image(systemName: "slider.horizontal.3").frame(width: 36, height: 36).contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("canvases.dataSettings.more"))
                }
            }
            if !editor.body.groups.isEmpty, !drawing.inProgress { destination }
        }
        .font(.subheadline)
        .padding(.horizontal, 6)
        .frame(minHeight: 40)
        .glassEffect(.regular.interactive(), in: .capsule)
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame = $0 }
    }

    private func showStyle() {
        guard let tool = drawing.drawing else { return }
        TopPopover.present(CanvasToolStyleList(drawing: drawing, tool: tool), from: frame, size: CGSize(width: 340, height: 460))
    }

    private func swatch(_ color: String) -> Color {
        Color(uiColor: UIColor(css: CSSColor(ThemeColor.hex(color)) ?? CSSColor("#3b82f6")!))
    }

    private var routeModes: some View {
        HStack(spacing: 0) {
            ForEach(CanvasRouteModes.all, id: \.self) { mode in
                Button { drawing.setRouteMode(mode) } label: {
                    Image(systemName: CanvasRouteModes.symbol(mode))
                        .foregroundStyle(drawing.routeMode == mode ? AnyShapeStyle(Color.white) : AnyShapeStyle(.primary))
                        .frame(width: 30, height: 30)
                        .background { if drawing.routeMode == mode { Circle().fill(Theme.primary) } }
                        .frame(width: 36, height: 36)
                        .contentShape(.rect)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text(LocalizedStringKey(stringLiteral: "directions.modes.\(mode)")))
                .accessibilityAddTraits(drawing.routeMode == mode ? .isSelected : [])
            }
        }
    }

    private static let isochroneModes: [(IsochroneMode, String, LocalizedStringKey)] = [
        (.walk, "figure.walk", "isochrone.modeWalk"), (.bike, "bicycle", "isochrone.modeBike"),
        (.car, "car", "isochrone.modeCar"), (.transit, "tram", "isochrone.modeTransit"),
    ]

    private var isochrone: some View {
        HStack(spacing: 2) {
            Menu {
                Picker("isochrone.modeWalk", selection: Binding(get: { drawing.isochroneMode }, set: { drawing.setIsochrone(mode: $0) })) {
                    ForEach(Self.isochroneModes, id: \.0) { mode, symbol, label in Label(label, systemImage: symbol).tag(mode) }
                }
            } label: {
                Image(systemName: Self.isochroneModes.first { $0.0 == drawing.isochroneMode }?.1 ?? "figure.walk")
                    .frame(width: 36, height: 36).contentShape(.rect)
            }
            .accessibilityLabel(Text(Self.isochroneModes.first { $0.0 == drawing.isochroneMode }?.2 ?? "isochrone.modeWalk"))
            Menu {
                Picker("isochrone.minutes", selection: Binding(get: { drawing.isochroneMinutes }, set: { drawing.setIsochrone(minutes: $0) })) {
                    ForEach(Array(stride(from: Isochrone.minMinutes, through: Isochrone.maxMinutes(for: drawing.isochroneMode), by: Isochrone.minuteStep)),
                            id: \.self) { minutes in
                        Text(verbatim: t("isochrone.minutes", ["count": minutes], count: minutes)).tag(minutes)
                    }
                }
            } label: {
                Text(verbatim: t("isochrone.minutes", ["count": drawing.isochroneMinutes], count: drawing.isochroneMinutes))
                    .monospacedDigit()
                    .fixedSize()
                    .padding(.horizontal, 6)
                    .frame(height: 36)
                    .contentShape(.rect)
            }
        }
        .foregroundStyle(.primary)
    }

    /// `canvases.groups.destination`: the canvas or a group, indented by depth; choosing one selects it.
    private var destination: some View {
        Menu {
            Picker("canvases.groups.destination", selection: Binding(get: { editor.destination ?? "" },
                                                                    set: { editor.select($0.isEmpty ? nil : $0) })) {
                Label("canvases.groups.canvas", systemImage: "square.3.layers.3d").tag("")
                ForEach(CanvasStack.groupOptions(editor.entries), id: \.id) { option in
                    Text(verbatim: String(repeating: "    ", count: option.depth) + option.name).tag(option.id)
                }
            }
        } label: {
            Label {
                Text(verbatim: editor.destination.flatMap { id in editor.body.groups.first { $0.id == id }?.name } ?? t("canvases.groups.canvas"))
                    .lineLimit(1)
            } icon: {
                Image(systemName: editor.destination == nil ? "square.3.layers.3d" : "folder")
            }
            .padding(.horizontal, 8)
            .frame(height: 36)
            .contentShape(.rect)
        }
        .foregroundStyle(.primary)
        .accessibilityHint(Text("canvases.groups.destination"))
    }
}

/// The full style list for the next mark, as a popover over the map.
private struct CanvasToolStyleList: View {
    let drawing: CanvasDrawingStore
    let tool: AnnotationTool

    var body: some View {
        let style = drawing.style(tool)
        let preview = CanvasAnnotation(style.merging(["tool": .string(tool.rawValue)]) { $1 })
        NavigationStack {
            Form {
                CanvasStyleRows(tool: CanvasTool(tool), style: AnnotationStyle.resolve(preview), color: drawing.color,
                                icon: AnnotationStyle.glyph(preview)) { option, value in
                    drawing.setStyle(option, value, for: tool)
                }
            }
            .environment(\.defaultMinListRowHeight, 44)
            .navigationTitle(Text(LocalizedStringKey(stringLiteral: "canvases.toolbar.tools.\(tool.rawValue)")))
            .navigationBarTitleDisplayMode(.inline)
        }
    }
}
