import Observation
import ParchmentKit
import SwiftUI

/// What the Layers tab's menus open: the group form, the store, and the delete confirmation.
@Observable
final class LayerActions {
    enum GroupForm: Identifiable {
        case create
        case edit(LayerGroup)

        var id: String {
            switch self {
            case .create: "create"
            case .edit(let group): group.id
            }
        }
    }

    var groupForm: GroupForm?
    var deleting: LayerItem?
    var isStoreOpen = false

    @ObservationIgnored let edits: LayerEditsStore
    @ObservationIgnored private let auth: AuthStore

    init(edits: LayerEditsStore = .shared, auth: AuthStore = .shared) {
        self.edits = edits
        self.auth = auth
    }

    /// Hiding a template is a write; removing an own row needs `layers:delete`.
    func canDelete(_ item: LayerItem) -> Bool {
        item.isTemplate || auth.permissions.isEmpty || auth.hasPermission(.only(.layersDelete))
    }

    func run(_ work: @escaping (LayerEditsStore) async -> Void) {
        Task { await work(edits) }
    }
}

/// `LayerItem.vue` / `LayerGroupItem.vue`'s menu: edit a custom group, move it, ungroup, archive, delete.
struct LayerMenuItems: View {
    @Environment(Router.self) private var router
    let item: LayerItem
    let parentId: String?
    let actions: LayerActions
    /// Groups it can move into: not itself, its own subgroups or where it already is.
    var moveTargets: [LayerGroup] = []

    var body: some View {
        if item.isLayer, item.isCustom {
            Button("layers.actions.editLayer", systemImage: "pencil") { router.push(.layerEditor(id: item.id)) }
        }
        if case .group(let group) = item, group.isCustom {
            Button("layers.actions.editGroup", systemImage: "pencil") { actions.groupForm = .edit(group) }
        }
        if !moveTargets.isEmpty {
            Menu {
                ForEach(moveTargets) { group in
                    Button(group.name) { actions.run { await $0.move(item, to: group.id) } }
                }
            } label: {
                Label("layers.actions.moveToGroup", systemImage: "folder")
            }
        }
        if item.isLayer, parentId != nil {
            Button("layers.actions.ungroupLayer", systemImage: "folder.badge.minus") { actions.run { await $0.move(item, to: nil) } }
        }
        Button("general.archive", systemImage: "archivebox") { actions.run { await $0.setArchived(item, true) } }
        if actions.canDelete(item) {
            Divider()
            Button(item.isLayer ? "layers.actions.deleteLayer" : "layers.actions.deleteGroup", systemImage: "trash", role: .destructive) {
                actions.deleting = item
            }
        }
    }
}

/// A row of the Layers tab: the icon, the name with the custom dot, a group's layer count, and the selector switch.
struct LayerRow: View {
    let item: LayerItem
    var count: Int?
    /// Layers inside a group follow the group's switch.
    var showsSwitch = true
    /// Leaves room for the chevron a group beside it ends in, so their switches line up.
    var alignsWithGroups = false
    let menu: LayerMenuItems
    var open: (() -> Void)?

    var body: some View {
        OpenableRow(open: open) {
            HStack(spacing: 10) {
                ItemIcon(item.icon ?? LucideIcon.fallback, iconPack: .lucide, color: .cobalt, size: .sm, variant: .ghost)
                Text(verbatim: item.name).lineLimit(1)
                if item.isCustom {
                    Circle().fill(Theme.primary).frame(width: 6, height: 6)
                        .accessibilityLabel(Text("layers.badges.custom"))
                }
                if let count {
                    Text(count, format: .number)
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 1)
                        .background(.fill.tertiary, in: .capsule)
                }
            }
        } trailing: {
            MoreMenu(width: 28) { menu }
            if showsSwitch {
                Toggle(isOn: Binding(get: { showInSelector }, set: { show in menu.actions.run { await $0.setShowInSelector(item, show) } })) {
                    Text(verbatim: item.name)
                }
                .labelsHidden()
            }
        }
        .padding(.trailing, alignsWithGroups ? Self.chevronRoom : 0)
        .contextMenu { menu }
    }

    private static let chevronRoom: CGFloat = 18

    private var showInSelector: Bool {
        switch item {
        case .layer(let layer): layer.showInLayerSelector
        case .group(let group): group.showInLayerSelector
        }
    }
}

extension View {
    func layerActions(_ actions: LayerActions) -> some View {
        modifier(LayerActionsModifier(actions: actions))
    }
}

private struct LayerActionsModifier: ViewModifier {
    @Bindable var actions: LayerActions

    func body(content: Content) -> some View {
        content
            .sheet(item: $actions.groupForm) { LayerGroupForm(mode: $0, edits: actions.edits) }
            .sheet(isPresented: $actions.isStoreOpen) { LayerStoreSheet(edits: actions.edits) }
            .confirmationDialog(
                t("layers.delete.title", ["name": actions.deleting?.name ?? ""]),
                isPresented: Binding(get: { actions.deleting != nil }, set: { if !$0 { actions.deleting = nil } }),
                titleVisibility: .visible,
                presenting: actions.deleting
            ) { item in
                Button("general.delete", role: .destructive) { actions.run { await $0.delete(item) } }
                Button("general.cancel", role: .cancel) {}
            } message: { item in
                if !item.isLayer { Text("layers.delete.groupDescription") }
            }
    }
}
