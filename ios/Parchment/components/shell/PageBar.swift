import SwiftUI
import UIKit

extension EnvironmentValues {
    /// The page is in the Mac's floating card (`MacPagePane`), whose bar draws its title, search and actions.
    @Entry var isInPagePane = false
}

extension View {
    /// A page's title, search, trailing actions and the less frequent ones for the overflow menu. iPhone and iPad put
    /// them in the navigation bar; the Mac's card draws them in its own header, since Catalyst would move a card page's
    /// navigation bar into the window toolbar.
    func pageBar<Actions: View, Overflow: View>(title: Text? = nil, search: Binding<String>? = nil,
                                                prompt: LocalizedStringResource? = nil,
                                                @ViewBuilder actions: () -> Actions,
                                                @ViewBuilder overflow: () -> Overflow) -> some View {
        modifier(PageBarModifier(title: title, search: search, prompt: prompt, actions: actions(), overflow: overflow()))
    }

    func pageBar<Actions: View>(title: Text? = nil, search: Binding<String>? = nil, prompt: LocalizedStringResource? = nil,
                                @ViewBuilder actions: () -> Actions) -> some View {
        pageBar(title: title, search: search, prompt: prompt, actions: actions) { EmptyView() }
    }

    func pageBar(title: Text? = nil, search: Binding<String>? = nil, prompt: LocalizedStringResource? = nil) -> some View {
        modifier(PageBarModifier(title: title, search: search, prompt: prompt, actions: Optional<EmptyView>.none,
                                 overflow: EmptyView()))
    }
}

/// What a page declares for the card's header. An inner page's fields win over its container's.
struct PaneBarContent {
    var title: Text?
    var search: Search?
    var actions: AnyView?

    struct Search {
        var text: Binding<String>
        var prompt: String
    }

    func filling(from outer: PaneBarContent) -> PaneBarContent {
        PaneBarContent(title: title ?? outer.title, search: search ?? outer.search, actions: actions ?? outer.actions)
    }
}

struct PaneBarKey: PreferenceKey {
    static let defaultValue = PaneBarContent()
    static func reduce(value: inout PaneBarContent, nextValue: () -> PaneBarContent) {
        value = value.filling(from: nextValue())
    }
}

/// A page that draws its own title row with Back and Close, so the card reserves no header row above it.
struct PaneOwnsHeaderKey: PreferenceKey {
    static let defaultValue = false
    static func reduce(value: inout Bool, nextValue: () -> Bool) { value = value || nextValue() }
}

extension View {
    func paneOwnsHeader() -> some View { preference(key: PaneOwnsHeaderKey.self, value: true) }
}

/// Whether the page has a search field, which sets the header's height before its contents are known.
struct PaneBarHasSearchKey: PreferenceKey {
    static let defaultValue = false
    static func reduce(value: inout Bool, nextValue: () -> Bool) { value = value || nextValue() }
}

private struct PageBarModifier<Actions: View, Overflow: View>: ViewModifier {
    let title: Text?
    let search: Binding<String>?
    let prompt: LocalizedStringResource?
    let actions: Actions?
    let overflow: Overflow

    private var hasOverflow: Bool { Overflow.self != EmptyView.self }

    @Environment(\.isInPagePane) private var inPane

    func body(content: Content) -> some View {
        if inPane {
            content
                .transformPreference(PaneBarKey.self) { inner in inner = inner.filling(from: declared) }
                .transformPreference(PaneBarHasSearchKey.self) { $0 = $0 || search != nil }
        } else {
            content
                .modifier(SearchableIfSet(text: search, prompt: prompt))
                .modifier(NavigationTitleIfSet(title: title))
                .modifier(TrailingToolbarIfSet(actions: actions, overflow: hasOverflow ? overflow : nil))
        }
    }

    private var declared: PaneBarContent {
        PaneBarContent(title: title, search: search.map { PaneBarContent.Search(text: $0, prompt: prompt.map { String(localized: $0) } ?? "") },
                       actions: paneActions)
    }

    private var paneActions: AnyView? {
        guard actions != nil || hasOverflow else { return nil }
        return AnyView(Group {
            actions
            if hasOverflow {
                Menu { overflow } label: { Label("general.more", systemImage: "ellipsis") }
            }
        })
    }
}

private struct SearchableIfSet: ViewModifier {
    let text: Binding<String>?
    let prompt: LocalizedStringResource?

    func body(content: Content) -> some View {
        if let text {
            content.searchable(text: text, placement: .navigationBarDrawer(displayMode: .always), prompt: prompt.map { Text($0) })
        } else {
            content
        }
    }
}

private struct NavigationTitleIfSet: ViewModifier {
    let title: Text?

    func body(content: Content) -> some View {
        if let title { content.navigationTitle(title) } else { content }
    }
}

/// Close, then the page's actions, then its overflow menu: the order iPhone Duo's vertical bar reads top to bottom.
private struct TrailingToolbarIfSet<Actions: View, Overflow: View>: ViewModifier {
    let actions: Actions?
    let overflow: Overflow?

    func body(content: Content) -> some View {
        if actions != nil || overflow != nil {
            content
                .toolbar {
                    SheetCloseItem()
                    if let actions, Actions.self != EmptyView.self { BarItem(placement: .topBarTrailing, priority: .high) { actions } }
                    if let overflow { OverflowItems { overflow } }
                }
                .declaresSheetClose()
        } else {
            content
        }
    }
}

/// Maps' card header: back, the page's title and actions, close, and the page's search field beneath.
struct PaneBar: View {
    let content: PaneBarContent
    let fallbackTitle: LocalizedStringKey?

    @Environment(Router.self) private var router

    static let rowHeight: CGFloat = 44
    static let searchHeight: CGFloat = 40
    /// Maps' card header items.
    static let itemSize: CGFloat = 28

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 4) {
                if router.contentStack.count > 1 {
                    Button("general.back", systemImage: "chevron.backward") { router.back() }
                        .glyphButton(width: Self.itemSize, filled: true)
                }
                title.font(.title2.bold()).lineLimit(1)
                Spacer(minLength: 0)
                content.actions.glyphButton(width: Self.itemSize)
                Button("general.close", systemImage: "xmark", role: .close) { router.home() }
                    .help(Text("general.close"))
                    .glyphButton(width: Self.itemSize, filled: true)
            }
            .labelStyle(.iconOnly)
            .font(.body.weight(.medium))
            .tint(.primary)
            .frame(height: Self.rowHeight)

            if let search = content.search {
                PaneSearchField(text: search.text, prompt: search.prompt)
                    .frame(height: Self.searchHeight - 4)
                    .padding(.bottom, 4)
            }
        }
        .padding(.horizontal, 12)
    }

    @ViewBuilder
    private var title: some View {
        if let title = content.title {
            title
        } else if let fallbackTitle {
            Text(fallbackTitle)
        }
    }
}

/// The system search field, as Maps' cards have it.
private struct PaneSearchField: UIViewRepresentable {
    @Binding var text: String
    let prompt: String

    func makeUIView(context: Context) -> UISearchTextField {
        let field = UISearchTextField()
        field.returnKeyType = .search
        field.delegate = context.coordinator
        field.addTarget(context.coordinator, action: #selector(Coordinator.changed(_:)), for: .editingChanged)
        field.setContentHuggingPriority(.defaultLow, for: .horizontal)
        return field
    }

    func updateUIView(_ field: UISearchTextField, context: Context) {
        context.coordinator.text = $text
        if field.text != text { field.text = text }
        field.placeholder = prompt
    }

    func makeCoordinator() -> Coordinator { Coordinator(text: $text) }

    final class Coordinator: NSObject, UITextFieldDelegate {
        var text: Binding<String>

        init(text: Binding<String>) { self.text = text }

        @objc func changed(_ field: UISearchTextField) { text.wrappedValue = field.text ?? "" }

        func textFieldShouldReturn(_ field: UITextField) -> Bool {
            field.resignFirstResponder()
            return true
        }
    }
}
