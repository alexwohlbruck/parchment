import SwiftUI

/// A plain bar button in the label colour (HIG): only a sheet's confirming action takes the accent, which its role fills in.
struct BarItem<Content: View>: ToolbarContent {
    var placement: ToolbarItemPlacement = .automatic
    /// `.high` keeps a frequent or badged group out of the overflow menu longest on a short vertical bar.
    var priority: BarPriority = .automatic
    @ViewBuilder var content: Content

    var body: some ToolbarContent {
        #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
        if #available(iOS 27.0, *) {
            group.visibilityPriority(priority.system)
        } else {
            group
        }
        #else
        group
        #endif
    }

    private var group: some ToolbarContent {
        ToolbarItemGroup(placement: placement) { content.tint(.primary) }
    }
}

enum BarPriority {
    case automatic, high, low

    #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
    @available(iOS 27.0, *)
    var system: ToolbarItemVisibilityPriority {
        switch self {
        case .automatic: .automatic
        case .high: .high
        case .low: .low
        }
    }
    #endif
}

/// A bar's less frequent actions, in the system overflow menu (the ellipsis is reserved for it). Before iOS 27 they
/// sit in a "More" menu at the bar's trailing end.
struct OverflowItems<Content: View>: ToolbarContent {
    @ViewBuilder var content: Content

    var body: some ToolbarContent {
        #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
        if #available(iOS 27.0, *) {
            ToolbarOverflowMenu { content }
        } else {
            menu
        }
        #else
        menu
        #endif
    }

    private var menu: some ToolbarContent {
        BarItem(placement: .topBarTrailing) {
            Menu("general.more", systemImage: "ellipsis") { content }
        }
    }
}

/// Where a bar's navigation and confirming items go. iPhone Duo's vertical bar reads top to bottom: Close or Cancel,
/// then the confirming action, then the page's groups (HIG, Designing for iPhone Duo › Vertical controls). A horizontal
/// bar keeps Close at its trailing end with the confirming action just before it.
enum BarSlot: Equatable {
    /// `.cancellationAction`: the top of a vertical bar, the leading end of a horizontal one.
    case cancellation
    /// `.topBarPinnedTrailing`: the trailing end of a horizontal bar; on a vertical bar, after `.cancellation`. Holds one item.
    case pinnedTrailing
    /// `.confirmationAction`: after the page's trailing items.
    case confirmation
    /// `.topBarTrailing`, for toolchains and systems without the pinned placement.
    case trailing

    /// The pinned placement exists from the iOS 27 SDK and system; on the Mac the window toolbar keeps the old order.
    static var hasPinned: Bool {
        #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
        if #available(iOS 27.0, *) { return true }
        #endif
        return false
    }

    static func close(vertical: Bool, pinned: Bool = true) -> BarSlot {
        guard pinned else { return .trailing }
        return vertical ? .cancellation : .pinnedTrailing
    }

    static func confirm(vertical: Bool, pinned: Bool = true) -> BarSlot {
        pinned && vertical ? .pinnedTrailing : .confirmation
    }

    var placement: ToolbarItemPlacement {
        switch self {
        case .cancellation: return .cancellationAction
        case .confirmation: return .confirmationAction
        case .trailing: return .topBarTrailing
        case .pinnedTrailing:
            #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
            if #available(iOS 27.0, *) { return .topBarPinnedTrailing }
            #endif
            return .topBarTrailing
        }
    }
}

/// Close as a bar item: first on a vertical bar, last on a horizontal one. Never `.confirmationAction`, which fills it
/// with the accent.
struct CloseItem: ToolbarContent {
    let action: () -> Void

    var body: some ToolbarContent {
        BarEdgeReader { vertical in
            BarItem(placement: BarSlot.close(vertical: vertical, pinned: BarSlot.hasPinned).placement) {
                Button(role: .close, action: action)
            }
        }
    }
}

/// A sheet's one confirming action (Done, Save, Add, Send), drawn as a symbol in the accent with its title kept for
/// overflow and accessibility. It follows Close or Cancel directly on a vertical bar, and shows progress while `busy`.
struct ConfirmItem: ToolbarContent {
    let title: LocalizedStringKey
    var systemImage = "checkmark"
    var disabled = false
    var busy = false
    let action: () -> Void

    init(_ title: LocalizedStringKey = "general.done", systemImage: String = "checkmark", disabled: Bool = false,
         busy: Bool = false, action: @escaping () -> Void) {
        self.title = title
        self.systemImage = systemImage
        self.disabled = disabled
        self.busy = busy
        self.action = action
    }

    var body: some ToolbarContent {
        BarEdgeReader { vertical in
            ToolbarItem(placement: BarSlot.confirm(vertical: vertical, pinned: BarSlot.hasPinned).placement) {
                if busy {
                    ProgressView()
                } else {
                    Button(title, systemImage: systemImage, role: .confirm, action: action).disabled(disabled)
                }
            }
        }
    }
}

/// Cancel, which discards a form: the top of a vertical bar and the leading end of a horizontal one.
struct CancelItem: ToolbarContent {
    var title: LocalizedStringKey = "general.cancel"
    var disabled = false
    let action: () -> Void

    var body: some ToolbarContent {
        BarItem(placement: .cancellationAction) {
            Button(title, systemImage: "xmark", role: .cancel, action: action).disabled(disabled)
        }
    }
}

/// The list's Edit toggle with a symbol, so it can join a vertical bar; the system `EditButton` is text and stays horizontal.
struct EditItem: View {
    @Environment(\.editMode) private var editMode

    var body: some View {
        let editing = editMode?.wrappedValue.isEditing == true
        Button(editing ? "general.done" : "general.edit", systemImage: editing ? "checkmark" : "pencil") {
            withAnimation { editMode?.wrappedValue = editing ? .inactive : .active }
        }
    }
}

/// Hands its content whether the bar is vertical (iPhone Duo's side bar). Older toolchains, systems and Catalyst always
/// have a horizontal bar.
struct BarEdgeReader<Content: ToolbarContent>: ToolbarContent {
    @ToolbarContentBuilder let content: (Bool) -> Content

    var body: some ToolbarContent {
        #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
        if #available(iOS 27.1, *) {
            VerticalEdge(content: content)
        } else {
            content(false)
        }
        #else
        content(false)
        #endif
    }
}

#if compiler(>=6.4) && !targetEnvironment(macCatalyst)
@available(iOS 27.1, *)
private struct VerticalEdge<Content: ToolbarContent>: ToolbarContent {
    let content: (Bool) -> Content
    @Environment(\.toolbarVerticalEdge) private var edge

    var body: some ToolbarContent { content(edge != nil) }
}
#endif
