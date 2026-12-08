import SwiftUI

/// `CanvasToolbar.vue`: the floating tool bar over the map while a canvas is open, with its options row and hint
/// above it. Line, Shape and Text hold groups of tools behind one button that remembers the last one used.
struct CanvasToolbarOverlay: View {
    private let map = MapStore.shared
    private let canvases = CanvasMapStore.shared
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack(alignment: .bottom) {
            if let editor = canvases.editing, editor.phase == .ready, !isSheetFull {
                CanvasToolbar(editor: editor)
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { canvases.toolbarHeight = $0 + 10 }
                    .padding(.bottom, max(map.contentSheetCover, 0) + 10)
                    .onDisappear { canvases.toolbarHeight = 0 }
                    .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .animation(reduceMotion ? .easeInOut(duration: 0.2) : .spring(duration: 0.35), value: isSheetFull)
    }

    /// At the full detent there's no map left to draw on.
    private var isSheetFull: Bool { map.contentSheetCover > map.screenHeight * 0.8 }
}

struct CanvasToolbar: View {
    let editor: CanvasEditorStore
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var drawing: CanvasDrawingStore { editor.drawing }
    static let buttonWidth: CGFloat = 40

    var body: some View {
        VStack(spacing: 8) {
            if let key = drawing.hintKey {
                Text(LocalizedStringKey(key))
                    .font(.footnote)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .glassEffect(.regular.interactive(), in: .capsule)
                    .accessibilityAddTraits(.updatesFrequently)
                    .transition(motion)
                    .onAppear { UIAccessibility.post(notification: .announcement, argument: t(key)) }
            }
            if drawing.drawing != nil || showsDestination {
                CanvasToolOptions(editor: editor).transition(motion)
            }
            ViewThatFits(in: .horizontal) {
                bar
                ScrollView(.horizontal) { bar.padding(.horizontal, 8) }.scrollIndicators(.hidden)
            }
        }
        .padding(.horizontal, 8)
        .animation(reduceMotion ? .easeInOut(duration: 0.15) : .smooth(duration: 0.25), value: drawing.tool)
        .animation(reduceMotion ? .easeInOut(duration: 0.15) : .smooth(duration: 0.25), value: drawing.hintKey)
        .background { CanvasShortcuts(editor: editor) }
    }

    private var motion: AnyTransition { reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity) }

    private var showsDestination: Bool { !editor.body.groups.isEmpty && !drawing.inProgress }

    private var bar: some View {
        HStack(spacing: 8) {
            HStack(spacing: 0) {
                ForEach(CanvasDrawingStore.Slot.allCases, id: \.self) { slot in
                    CanvasToolSlot(slot: slot, drawing: drawing)
                }
            }
            .padding(.horizontal, 4)
            .glassEffect(.regular.interactive(), in: .capsule)
            HStack(spacing: 0) {
                toolButton(symbol: "arrow.uturn.backward", label: "canvases.toolbar.undoEdit", enabled: editor.canUndo) { editor.undo() }
                if drawing.inProgress {
                    toolButton(symbol: "checkmark", label: "general.done", enabled: drawing.canFinish, prominent: true) {
                        drawing.finish()
                        Haptics.play(.success)
                    }
                } else {
                    toolButton(symbol: "arrow.uturn.forward", label: "canvases.toolbar.redoEdit", enabled: editor.canRedo) { editor.redo() }
                }
            }
            .padding(.horizontal, 4)
            .glassEffect(.regular.interactive(), in: .capsule)
        }
        .fixedSize()
    }

    private func toolButton(symbol: String, label: LocalizedStringKey, enabled: Bool, prominent: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 17, weight: prominent ? .semibold : .regular))
                .foregroundStyle(prominent ? AnyShapeStyle(Color.white) : AnyShapeStyle(.primary))
                .frame(width: 32, height: 32)
                .background { if prominent { Circle().fill(Theme.primary) } }
                .frame(width: Self.buttonWidth, height: 44)
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.35)
        .accessibilityLabel(Text(label))
    }
}

/// One button of the bar; a grouped one is a menu whose tap arms its remembered tool, and which opens on a long
/// press or when tapped while armed.
private struct CanvasToolSlot: View {
    let slot: CanvasDrawingStore.Slot
    let drawing: CanvasDrawingStore

    private var tool: CanvasTool? { drawing.tool(in: slot) }
    private var armed: Bool {
        slot == .select ? drawing.tool == nil : drawing.tool.map { CanvasDrawingStore.Slot.of($0) == slot } ?? false
    }

    var body: some View {
        if slot.tools.count > 1 {
            if armed {
                Menu { items } label: { glyph }
                    .tint(.primary)
                    .accessibilityHint(Text("canvases.toolbar.advanced"))
            } else {
                Menu { items } label: { glyph } primaryAction: { drawing.arm(tool) }
                    .tint(.primary)
                    .accessibilityHint(Text("canvases.toolbar.advanced"))
            }
        } else {
            Button { slot == .select ? drawing.disarm() : drawing.arm(tool) } label: { glyph }
                .buttonStyle(.plain)
        }
    }

    @ViewBuilder
    private var items: some View {
        ForEach(slot.tools, id: \.self) { tool in
            let unavailable = [.route, .isochrone].contains(tool) && !drawing.canRoute
            Button { drawing.arm(tool) } label: {
                Label(LocalizedStringKey(stringLiteral: "canvases.toolbar.tools.\(tool.rawValue)"), systemImage: CanvasToolSymbols.symbol(tool))
            }
            .disabled(unavailable)
        }
        if slot.tools.contains(where: { [.route, .isochrone].contains($0) }), !drawing.canRoute {
            Section { Text("canvases.toolbar.hints.routingUnavailable") }
        }
    }

    private var glyph: some View {
        Image(systemName: slot == .select ? "cursorarrow" : CanvasToolSymbols.symbol(tool ?? .pin))
            .font(.system(size: 17))
            .foregroundStyle(armed && slot != .select ? AnyShapeStyle(Color.white) : AnyShapeStyle(.primary))
            .frame(width: 32, height: 32)
            .background { if armed { Circle().fill(slot == .select ? AnyShapeStyle(.quaternary) : AnyShapeStyle(Theme.primary)) } }
            .overlay(alignment: .bottomTrailing) {
                if slot.tools.count > 1 {
                    Image(systemName: "triangle.fill").font(.system(size: 4)).rotationEffect(.degrees(135))
                        .foregroundStyle(armed ? AnyShapeStyle(Color.white.opacity(0.8)) : AnyShapeStyle(.secondary)).offset(x: -3, y: -3)
                }
            }
            .frame(width: CanvasToolbar.buttonWidth, height: 44)
            .contentShape(.rect)
            .accessibilityLabel(Text(slot == .select ? "canvases.toolbar.select" : LocalizedStringKey(stringLiteral: "canvases.toolbar.tools.\((tool ?? .pin).rawValue)")))
            .accessibilityAddTraits(armed ? .isSelected : [])
    }
}

enum CanvasToolSymbols {
    static func symbol(_ tool: CanvasTool) -> String {
        if let drawing = tool.drawing { return CanvasLayerNames.symbol(drawing) }
        return "eraser"
    }
}

enum CanvasRouteModes {
    static let all = ["walking", "cycling", "driving"]

    static func symbol(_ mode: String) -> String {
        switch mode {
        case "cycling": "bicycle"
        case "driving": "car"
        default: "figure.walk"
        }
    }
}

/// The web's single-key shortcuts, as hidden buttons so they show in the iPad shortcut overlay.
private struct CanvasShortcuts: View {
    let editor: CanvasEditorStore

    var body: some View {
        let off = editor.drawing.typing != nil || editor.textFocused
        Group {
            ForEach(Self.keys, id: \.tool) { item in
                Button(LocalizedStringKey(stringLiteral: "canvases.toolbar.tools.\(item.tool.rawValue)")) { editor.drawing.arm(item.tool) }
                    .keyboardShortcut(item.key, modifiers: [])
                    .accessibilityHidden(true)
            }
            Button("general.done") { editor.drawing.finish() }
                .keyboardShortcut(.return, modifiers: [])
                .accessibilityHidden(true)
                .disabled(!editor.drawing.inProgress)
            Button("general.close") { _ = editor.escape() }
                .keyboardShortcut(.escape, modifiers: [])
                .accessibilityHidden(true)
            Button("canvases.annotations.remove") { editor.deleteSelected() }
                .keyboardShortcut(.delete, modifiers: [])
                .accessibilityHidden(true)
                .disabled(editor.selectedAnnotation == nil || editor.drawing.isArmed)
        }
        .disabled(off)
        .opacity(0)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private static let keys: [(key: KeyEquivalent, tool: CanvasTool)] = [
        ("p", .pin), ("l", .line), ("r", .route), ("o", .polygon), ("e", .rectangle), ("i", .circle), ("t", .isochrone),
        ("d", .doodle), ("x", .erase), ("a", .text), ("n", .note),
    ]
}
