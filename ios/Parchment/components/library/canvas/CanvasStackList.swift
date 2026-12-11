import ParchmentKit
import SwiftUI

/// `CanvasStackList.vue`: the canvas's layers, marks and groups in draw order, groups folding in place. Rows reorder
/// by dragging among their siblings, and Move to group files them anywhere.
struct CanvasStackRows: View {
    let entries: [CanvasStack.Entry]
    let groupId: String?
    let editor: CanvasEditorStore
    @Binding var renaming: CanvasRename?

    var body: some View {
        ForEach(entries) { entry in
            switch entry {
            case .group(let group, let children):
                DisclosureGroup(isExpanded: Binding(get: { !group.collapsed }, set: { editor.setCollapsed(group.id, !$0) })) {
                    if children.isEmpty {
                        Text("canvases.groups.empty")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .frame(minHeight: 44)
                    } else {
                        AnyView(CanvasStackRows(entries: children, groupId: group.id, editor: editor, renaming: $renaming))
                    }
                } label: {
                    CanvasGroupRow(group: group, editor: editor, renaming: $renaming)
                }
            case .item(.layer(let layer)):
                CanvasLayerRow(layer: layer, editor: editor, renaming: $renaming)
            case .item(.annotation(let annotation)):
                CanvasAnnotationRow(annotation: annotation, editor: editor, renaming: $renaming)
            }
        }
        .onMove { editor.move(in: groupId, from: $0, to: $1, siblings: entries) }
    }
}

/// Which row is being renamed, and its current name.
struct CanvasRename: Identifiable {
    var id: String
    var title: LocalizedStringKey
    var name: String
}

private struct CanvasRowShell<Leading: View, Trailing: View, Menu: View>: View {
    let id: String
    let title: String
    let subtitle: String?
    let editor: CanvasEditorStore
    @ViewBuilder var leading: Leading
    @ViewBuilder var trailing: Trailing
    @ViewBuilder var menu: Menu

    var body: some View {
        HStack(spacing: 12) {
            leading
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: title).lineLimit(1)
                if let subtitle {
                    Text(verbatim: subtitle).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            Spacer(minLength: 0)
            trailing
            SwiftUI.Menu { menu } label: {
                Image(systemName: "ellipsis").frame(width: 32, height: 32).contentShape(.rect)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.secondary)
            .accessibilityLabel(Text("general.more"))
        }
        .padding(.vertical, 3)
        .frame(minHeight: 44)
        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 8))
        .contentShape(.rect)
        .onTapGesture { editor.select(editor.selectedId == id ? nil : id) }
        .listRowBackground(editor.selectedId == id || editor.freshId == id ? Color.accentColor.opacity(editor.freshId == id ? 0.2 : 0.12) : nil)
        .animation(.easeOut(duration: 0.4), value: editor.freshId == id)
        .contextMenu { menu }
        .id(id)
        .accessibilityAddTraits(editor.selectedId == id ? .isSelected : [])
    }
}

private struct VisibilityButton: View {
    let visible: Bool
    let toggle: () -> Void

    var body: some View {
        Button(action: toggle) {
            Image(systemName: visible ? "eye" : "eye.slash").frame(width: 32, height: 32).contentShape(.rect)
        }
        .buttonStyle(.borderless)
        .foregroundStyle(visible ? .secondary : .tertiary)
        .accessibilityLabel(Text(visible ? "canvases.layers.hide" : "canvases.layers.show"))
    }
}

/// Every group the row can be filed in, the canvas itself first.
private struct MoveToGroupMenu: View {
    let id: String
    let editor: CanvasEditorStore

    var body: some View {
        let options = CanvasStack.groupOptions(editor.entries).filter { $0.id != id }
        if !options.isEmpty {
            SwiftUI.Menu("canvases.groups.destination", systemImage: "folder") {
                Button("canvases.groups.canvas") { editor.move(id, to: nil, index: .max) }
                ForEach(options, id: \.id) { option in
                    Button(String(repeating: "   ", count: option.depth) + option.name) { editor.move(id, to: option.id, index: .max) }
                }
            }
        }
    }
}

struct CanvasLayerRow: View {
    let layer: CanvasLayer
    let editor: CanvasEditorStore
    @Binding var renaming: CanvasRename?

    var body: some View {
        CanvasRowShell(id: layer.id, title: CanvasLayerNames.name(layer), subtitle: CanvasLayerNames.subtitle(layer), editor: editor) {
            Image(systemName: CanvasLayerNames.symbol(layer.kind))
                .scaledFont(15, relativeTo: .subheadline)
                .foregroundStyle(.secondary)
                .frame(width: 24)
        } trailing: {
            VisibilityButton(visible: layer.visible) { editor.setVisible(layer.id, !layer.visible) }
        } menu: {
            Button("canvases.layers.rename", systemImage: "pencil") {
                renaming = CanvasRename(id: layer.id, title: "canvases.layers.rename", name: CanvasLayerNames.name(layer))
            }
            if layer.kind == .style {
                Button("canvases.layers.edit", systemImage: "slider.horizontal.3") {
                    Router.shared.push(.layerEditor(id: layer.id, canvas: editor.id))
                }
            }
            if layer.kind == .data {
                Button("canvases.layers.edit", systemImage: "slider.horizontal.3") { editor.settingsLayerId = layer.id }
                if !layer.features.isEmpty {
                    Button("canvases.table.open", systemImage: "tablecells") { editor.tableLayerId = layer.id }
                }
            }
            MoveToGroupMenu(id: layer.id, editor: editor)
            Button("canvases.layers.remove", systemImage: "trash", role: .destructive) { editor.remove(layer.id) }
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button("canvases.layers.remove", systemImage: "trash", role: .destructive) { editor.remove(layer.id) }
        }
    }
}

struct CanvasGroupRow: View {
    let group: CanvasGroup
    let editor: CanvasEditorStore
    @Binding var renaming: CanvasRename?

    var body: some View {
        CanvasRowShell(id: group.id, title: group.name, subtitle: editor.destination == group.id ? String(localized: "canvases.groups.drawingHere") : nil,
                       editor: editor) {
            Image(systemName: "folder").scaledFont(15, relativeTo: .subheadline).foregroundStyle(.secondary).frame(width: 24)
        } trailing: {
            VisibilityButton(visible: group.visible) { editor.setVisible(group.id, !group.visible) }
        } menu: {
            Button("canvases.groups.rename", systemImage: "pencil") {
                renaming = CanvasRename(id: group.id, title: "canvases.groups.rename", name: group.name)
            }
            MoveToGroupMenu(id: group.id, editor: editor)
            Button("canvases.groups.remove", systemImage: "folder.badge.minus") { editor.ungroup(group.id) }
        }
    }
}

struct CanvasAnnotationRow: View {
    let annotation: CanvasAnnotation
    let editor: CanvasEditorStore
    @Binding var renaming: CanvasRename?
    private let app = AppStore.shared

    var body: some View {
        CanvasRowShell(id: annotation.id, title: name, subtitle: subtitle, editor: editor) {
            Image(systemName: CanvasLayerNames.symbol(annotation.tool))
                .font(.system(size: 9, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 16, height: 16)
                .background(Color(uiColor: UIColor(css: CSSColor(ThemeColor.hex(annotation.color ?? AnnotationStyle.defaultColor)) ?? CSSColor("#3B82F6")!)),
                            in: .rect(cornerRadius: 4))
                .frame(width: 24)
        } trailing: {
            Button { editor.zoom(to: annotation.id) } label: {
                Image(systemName: "scope").frame(width: 32, height: 32).contentShape(.rect)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.secondary)
            .accessibilityLabel(Text("canvases.annotations.zoomTo"))
        } menu: {
            Button("canvases.annotations.rename", systemImage: "pencil") {
                renaming = CanvasRename(id: annotation.id, title: "canvases.annotations.rename", name: annotation.label ?? "")
            }
            MoveToGroupMenu(id: annotation.id, editor: editor)
            Button("canvases.annotations.remove", systemImage: "trash", role: .destructive) { editor.remove(annotation.id) }
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button("canvases.annotations.remove", systemImage: "trash", role: .destructive) { editor.remove(annotation.id) }
        }
    }

    private var name: String {
        annotation.label?.nilIfEmpty ?? t("canvases.toolbar.tools.\(annotation.tool.rawValue)")
    }

    private var subtitle: String? {
        let measurement = AnnotationMetrics.measurement(annotation).map { AnnotationMetrics.format($0, app.unitSystem) }
        guard annotation.tool == .route, let mode = annotation.routedMode else { return measurement }
        return [t("directions.modes.\(mode)"), measurement].compactMap { $0 }.joined(separator: " · ")
    }
}

/// Names, second lines and symbols for stack rows.
@MainActor
enum CanvasLayerNames {
    static func name(_ layer: CanvasLayer) -> String {
        if let name = layer.name?.nilIfEmpty { return name }
        let source: String? = switch layer.kind {
        case .collection: layer.collectionId.flatMap { CollectionsStore.shared.byId[$0] }.map(CollectionDisplay.title)
        case .route: layer.routeId.flatMap(RoutesStore.shared.route).map(RouteEnvelope.title)
        case .library: layer.layerId.flatMap { id in LayersStore.shared.library.layers.first { $0.id == id }?.name }
        default: nil
        }
        return source ?? String(localized: "canvases.layers.missing")
    }

    static func subtitle(_ layer: CanvasLayer) -> String {
        guard layer.kind == .data else {
            return t("canvases.layers.kinds.\(layer.kind?.rawValue ?? "style")")
        }
        let count = layer.features.count
        return t("canvases.layers.renders.\(layer.render)") + " · "
            + t("canvases.layers.featureCount", ["count": count], count: count)
    }

    static func symbol(_ kind: CanvasLayer.Kind?) -> String {
        switch kind {
        case .style: "paintbrush"
        case .library: "square.3.layers.3d"
        case .collection: "bookmark"
        case .data: "tablecells"
        case .route: "point.topleft.down.to.point.bottomright.curvepath"
        case .people: "person.2"
        case nil: "questionmark.square.dashed"
        }
    }

    static func symbol(_ tool: AnnotationTool) -> String {
        switch tool {
        case .pin: "mappin"
        case .line: "line.diagonal"
        case .route: "point.topleft.down.to.point.bottomright.curvepath"
        case .polygon: "pentagon"
        case .rectangle: "square"
        case .circle: "circle"
        case .isochrone: "timer"
        case .doodle: "scribble"
        case .text: "textformat"
        case .note: "note.text"
        }
    }
}
