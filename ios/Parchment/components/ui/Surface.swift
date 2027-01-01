import SwiftUI

/// What a page is drawn on, as Maps draws it: Liquid Glass below full height, opaque grouped at full height
/// (`docs/native/design/surfaces.md`). Pages never pick a fill themselves; they read it from here.
enum Surface: Sendable {
    /// A sheet below full height, the iPad card and the Mac pane.
    case glass
    /// A sheet at full height, which the system draws opaque, or any page with Reduce Transparency on.
    case opaque

    /// Behind a page's content, and what its pinned headers fill with to mask content scrolling beneath them.
    var page: Color {
        self == .glass ? .clear : Color(.systemGroupedBackground)
    }

    /// The one fill for grouped content: list cells, cards and wells.
    var platter: Color {
        self == .glass ? Color(.tertiarySystemFill) : Color(.secondarySystemGroupedBackground)
    }
}

extension Color {
    /// The ring around a badge or the hollow of a route node, cutting a glyph out of what's beneath it. Never a
    /// surface: anything larger than a glyph takes its fill from `Surface`.
    static let knockout = Color(.systemBackground)
}

extension UIColor {
    static let knockout = UIColor.systemBackground
}

extension EnvironmentValues {
    @Entry var surface = Surface.opaque
    /// The Mac pane: controls on it draw a well rather than glass on glass.
    @Entry var isOnGlass = false
}

extension View {
    /// Draws this page's content on `surface`.
    func surface(_ surface: Surface) -> some View {
        environment(\.surface, surface)
    }

    /// The page's background for its surface: clear on glass, grouped at full height.
    func surfaceBackground() -> some View {
        modifier(SurfaceBackground())
    }

    /// Goes on every page a sheet's navigation stack shows: the stack paints an opaque background behind a pushed page,
    /// which would cover the sheet's glass.
    func clearsPushedBackground() -> some View {
        containerBackground(.clear, for: .navigation)
    }

    /// A `List` or `Form` in the one grouped style: inset sections on the page's surface. Its rows take their
    /// platter from `platterRows()`.
    func groupedList() -> some View {
        modifier(GroupedListStyle())
    }

    /// Gives every row inside a grouped list the surface's platter. Goes on the list's content, since a row background
    /// set on the list itself never reaches its cells; a row that sets its own background keeps it.
    func platterRows() -> some View {
        listRowBackground(PlatterFill())
    }

    /// A plain `List` with stock section headers. The Mac pins a plain list's header on a bordered platter, so there
    /// headers scroll away with their rows, as Maps' sidebar sections do; iPhone and iPad keep the plain list.
    func sectionedList() -> some View {
        modifier(SectionedList())
    }

    /// Lets a plain list's rows sit straight on the page's surface, with no cell fill of their own. On the Mac it also drops
    /// the full-width rules `sectionedList()`'s grouped sections draw around each header.
    func bareRows() -> some View {
        listRowBackground(Color.clear)
            .listSectionSeparator(UIDevice.current.userInterfaceIdiom == .mac ? .hidden : .automatic)
    }

    /// Glass for a control on an opaque page, or the well on a page that is already glass.
    func controlGlass(_ glass: Glass = .regular, in shape: some Shape) -> some View {
        modifier(ControlGlass(glass: glass, shape: shape))
    }
}

/// A `Form` in the one grouped style, its rows on the surface's platter.
struct GroupedForm<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        Form { content.platterRows() }
            .groupedList()
    }
}

/// A `List` in the same grouped style, for pages of records rather than controls.
struct GroupedList<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        List { content.platterRows() }
            .listStyle(.insetGrouped)
            .groupedList()
    }
}

/// A grouped list's cell background.
struct PlatterFill: View {
    @Environment(\.surface) private var surface

    var body: some View {
        surface.platter
    }
}

private struct SurfaceBackground: ViewModifier {
    @Environment(\.surface) private var surface

    func body(content: Content) -> some View {
        content.background(surface.page)
    }
}

private struct GroupedListStyle: ViewModifier {
    @Environment(\.surface) private var surface

    func body(content: Content) -> some View {
        content
            .scrollContentBackground(.hidden)
            .background(surface.page)
            .environment(\.defaultMinListRowHeight, 44)
    }
}

private struct SectionedList: ViewModifier {
    func body(content: Content) -> some View {
        if UIDevice.current.userInterfaceIdiom == .mac {
            content
                .listStyle(.grouped)
                .listSectionSpacing(.compact)
                .scrollContentBackground(.hidden)
        } else {
            content.listStyle(.plain)
        }
    }
}

private struct ControlGlass<S: Shape>: ViewModifier {
    let glass: Glass
    let shape: S
    @Environment(\.isOnGlass) private var isOnGlass

    func body(content: Content) -> some View {
        if isOnGlass {
            content.background(Color(.tertiarySystemFill), in: shape)
        } else {
            content.glassEffect(glass, in: shape)
        }
    }
}
