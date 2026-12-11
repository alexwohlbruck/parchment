import ParchmentKit
import SwiftUI

/// The web's ⌘K palette (`CommandPalette.vue`), as Spotlight on iPad: a glass panel in the window's top third over a
/// dimmed map. Commands and their arguments, pages and settings as the user types, and the Search command's places,
/// recents and Ask from the app's own suggestion list.
struct CommandPalette: View {
    @State private var highlighted = 0
    @State private var suggestions = SearchSuggestionsModel()
    @State private var settingsEntries: [SettingsSearchEntry] = []
    @FocusState private var fieldFocused: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @Environment(CommandStore.self) private var store
    @Environment(Router.self) private var router
    private let auth = AuthStore.shared

    static let width: CGFloat = 640
    private static let settingsLimit = 8

    var body: some View {
        GeometryReader { proxy in
            ZStack(alignment: .top) {
                Color.black.opacity(0.18)
                    .ignoresSafeArea()
                    .onTapGesture { store.closePalette() }
                    .accessibilityHidden(true)
                panel(maxHeight: proxy.size.height * 0.62)
                    .frame(width: min(Self.width, proxy.size.width - 32))
                    .padding(.top, proxy.size.height * 0.14)
            }
            .frame(maxWidth: .infinity)
        }
        .ignoresSafeArea(.keyboard)
        .onAppear { fieldFocused = true }
        .task(id: auth.permissions) {
            settingsEntries = SettingsSearch.entries(BasemapStyleService.shared.settingsIndex(), granted: auth.permissions,
                                                     translate: { Localized.string($0) })
        }
        .onChange(of: store.query) { _, query in
            highlighted = 0
            if store.isSearching { suggestions.update(query) }
        }
        .onChange(of: store.activeCommand?.id) { highlighted = 0 }
    }

    private func panel(maxHeight: CGFloat) -> some View {
        VStack(spacing: 0) {
            field
            if showsList {
                Divider()
                content.frame(maxHeight: maxHeight)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .glassEffect(.regular, in: .rect(cornerRadius: 26, style: .continuous))
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
        .accessibilityAction(.escape) { _ = store.escape() }
    }

    // MARK: Field

    private var field: some View {
        @Bindable var store = store
        return HStack(spacing: 10) {
            Image(systemName: store.activeCommand?.systemImage ?? "magnifyingglass")
                .font(.title3)
                .foregroundStyle(.secondary)
                .frame(width: 28)
                .accessibilityHidden(true)
            if let command = store.activeCommand {
                Text(command.name)
                    .font(.subheadline.weight(.medium))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(.tint.opacity(0.15), in: .capsule)
                    .lineLimit(1)
                    .fixedSize()
            }
            TextField(placeholder, text: $store.query)
                .font(.title3)
                .textFieldStyle(.plain)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .submitLabel(store.isSearching ? .search : .go)
                .focused($fieldFocused)
                .onSubmit(submit)
                .onKeyPress(.upArrow) { move(-1) }
                .onKeyPress(.downArrow) { move(1) }
                .onKeyPress(.tab) { complete() }
                .onKeyPress(.escape) {
                    _ = store.escape()
                    return .handled
                }
                .onKeyPress(.delete) {
                    guard store.query.isEmpty, store.activeCommand != nil else { return .ignored }
                    store.backOut()
                    return .handled
                }
                .accessibilityAddTraits(.isSearchField)
            if !store.query.isEmpty {
                Button { store.query = "" } label: {
                    Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("general.clearSearch"))
                .help(Text("general.clearSearch"))
            }
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 56)
    }

    private var placeholder: LocalizedStringKey {
        if store.isSearching { return "palette.placeholder.default" }
        return store.activeCommand == nil ? "palette.placeholder.command" : "palette.placeholder.argument"
    }

    private var showsList: Bool {
        !store.isSearching || !store.query.isEmpty || !suggestions.groups.isEmpty
    }

    // MARK: Lists

    @ViewBuilder
    private var content: some View {
        if store.isSearching {
            SearchSuggestionList(model: suggestions) { store.closePalette() }
                .frame(minHeight: 320)
        } else {
            let sections = sections
            if sections.isEmpty {
                Text(store.activeCommand == nil ? "palette.noResults" : "palette.commands.search.noResults")
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, minHeight: 88)
            } else {
                rows(sections)
            }
        }
    }

    private func rows(_ sections: [PaletteSection]) -> some View {
        let flat = sections.flatMap(\.rows)
        return ScrollViewReader { scroller in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0, pinnedViews: []) {
                    ForEach(sections) { section in
                        if let title = section.title {
                            Text(title)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.secondary)
                                .padding(.horizontal, 12)
                                .padding(.top, 12)
                                .padding(.bottom, 4)
                                .accessibilityAddTraits(.isHeader)
                        }
                        ForEach(section.rows) { row in
                            let index = flat.firstIndex { $0.id == row.id } ?? 0
                            PaletteRowView(row: row, isHighlighted: index == highlighted) { run(row) }
                                .id(row.id)
                                .onHover { if $0 { highlighted = index } }
                        }
                    }
                }
                .padding(8)
            }
            .scrollBounceBehavior(.basedOnSize)
            .onChange(of: highlighted) { _, index in
                guard flat.indices.contains(index) else { return }
                scroller.scrollTo(flat[index].id)
            }
        }
    }

    /// What the list shows for the current step, top to bottom, the order arrow keys follow.
    private var sections: [PaletteSection] {
        let query = store.query
        if let argument = store.activeArgument {
            let options = FuzzyFilter.filter(argument.options(), term: query) { [$0.name, $0.description] }
            let selected = argument.selected()
            return [PaletteSection(id: "argument", title: argument.name, rows: options.map {
                .option($0, kind: argument.kind, isSelected: $0.value == selected)
            })]
        }
        let groups = CommandGroups.groups(global: CommandCatalog.commands(), contextual: store.contextualCommands,
                                          query: query, uses: store.uses, now: .now)
        let commandSections = groups.map { group in
            PaletteSection(id: group.id, title: title(group.heading), rows: group.items.map { .command($0) })
        }
        guard !query.trimmingCharacters(in: .whitespaces).isEmpty else { return commandSections }
        let pages = FuzzyFilter.filter(CommandCatalog.gotoPages, term: query) { [$0.option.name] }
        let settings = SettingsSearch.search(query, in: settingsEntries).prefix(Self.settingsLimit)
        let contextCount = groups.prefix { if case .context = $0.heading { true } else { false } }.count
        let pageSection = pages.isEmpty ? [] : [PaletteSection(id: "pages", title: t("palette.commands.goto.name"),
                                                               rows: pages.map { .page($0.option) })]
        let settingsSection = settings.isEmpty ? [] : [PaletteSection(id: "settings", title: t("settings.title"),
                                                                      rows: settings.map { .setting($0) })]
        return Array(commandSections.prefix(contextCount)) + pageSection + Array(commandSections.dropFirst(contextCount)) + settingsSection
    }

    private func title(_ heading: CommandGroups.Group.Heading) -> String {
        switch heading {
        case .context(let name): name
        case .suggested: t("palette.suggested")
        case .category(let category): t(category.headingKey)
        }
    }

    // MARK: Keys

    private var flatRows: [PaletteRow] { store.isSearching ? [] : sections.flatMap(\.rows) }

    private func move(_ step: Int) -> KeyPress.Result {
        let count = flatRows.count
        guard count > 0 else { return .ignored }
        highlighted = (highlighted + step + count) % count
        return .handled
    }

    /// Return runs the highlighted row; in Search, it searches for what's typed, as the web's Enter.
    private func submit() {
        if store.isSearching {
            let query = store.query.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !query.isEmpty else { return }
            store.closePalette()
            router.push(SearchResults.route(query: query))
            return
        }
        let rows = flatRows
        guard rows.indices.contains(highlighted) else { return }
        run(rows[highlighted])
        fieldFocused = true
    }

    /// Tab opens the highlighted command's arguments, or in Search asks the typed question.
    private func complete() -> KeyPress.Result {
        if store.isSearching {
            let query = store.query.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !query.isEmpty, AskStore.shared.isOffered else { return .ignored }
            store.closePalette()
            router.push(.ask(AskQuery(question: query)))
            return .handled
        }
        let rows = flatRows
        guard rows.indices.contains(highlighted), case .command(let command) = rows[highlighted], !command.arguments.isEmpty
        else { return .ignored }
        store.choose(command)
        return .handled
    }

    private func run(_ row: PaletteRow) {
        switch row {
        case .command(let command): store.choose(command)
        case .option(let option, _, _): store.chooseArgument(option.value)
        case .page(let option):
            store.closePalette()
            CommandCatalog.gotoPages.first { $0.option == option }.map { router.push($0.route) }
        case .setting(let entry):
            store.closePalette()
            router.open(entry.path)
        }
    }
}

private struct PaletteSection: Identifiable {
    let id: String
    let title: String?
    let rows: [PaletteRow]
}

private enum PaletteRow: Identifiable {
    case command(PaletteCommand)
    case option(ArgumentOption, kind: CommandArgument.Kind, isSelected: Bool)
    case page(ArgumentOption)
    case setting(SettingsSearchEntry)

    var id: String {
        switch self {
        case .command(let command): "command:\(command.context ?? ""):\(command.id)"
        case .option(let option, _, _): "option:\(option.value)"
        case .page(let option): "page:\(option.value)"
        case .setting(let entry): "setting:\(entry.pageId):\(entry.sectionId):\(entry.title)"
        }
    }
}

/// One row: an icon, the name over a secondary line, and its shortcut or a check at the trailing edge.
private struct PaletteRowView: View {
    let row: PaletteRow
    let isHighlighted: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                icon.frame(width: 28)
                VStack(alignment: .leading, spacing: 1) {
                    Text(title).font(.body).foregroundStyle(.primary)
                    if let subtitle {
                        Text(subtitle).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Spacer(minLength: 8)
                trailing
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .frame(minHeight: 44)
            .background {
                if isHighlighted {
                    RoundedRectangle(cornerRadius: 12, style: .continuous).fill(.tint.opacity(0.16))
                }
            }
            .contentShape(.rect(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .contentShape(.hoverEffect, .rect(cornerRadius: 12, style: .continuous))
        .accessibilityAddTraits(isHighlighted ? .isSelected : [])
    }

    @ViewBuilder
    private var icon: some View {
        switch row {
        case .option(let option, .color, _):
            if let accent = AccentColor(rawValue: option.value) {
                Circle().fill(accent.swatch).frame(width: 18, height: 18).accessibilityHidden(true)
            }
        default:
            if let systemImage {
                Image(systemName: systemImage).font(.body).foregroundStyle(.secondary).accessibilityHidden(true)
            }
        }
    }

    private var systemImage: String? {
        switch row {
        case .command(let command): command.systemImage
        case .option(let option, _, _): option.systemImage
        case .page(let option): option.systemImage
        case .setting: "gearshape"
        }
    }

    private var title: String {
        switch row {
        case .command(let command): command.arguments.isEmpty ? command.name : command.name + "…"
        case .option(let option, _, _), .page(let option): option.name
        case .setting(let entry): entry.title
        }
    }

    private var subtitle: String? {
        switch row {
        case .command(let command): command.description
        case .option(let option, _, _), .page(let option): option.description
        case .setting(let entry): entry.subtitle
        }
    }

    @ViewBuilder
    private var trailing: some View {
        switch row {
        case .command(let command):
            if let shortcut = command.shortcut {
                Text(verbatim: shortcut.combo.glyphs)
                    .font(.subheadline.monospaced())
                    .foregroundStyle(.secondary)
                    .accessibilityHidden(true)
            }
        case .option(_, _, true):
            Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(.tint)
        default:
            EmptyView()
        }
    }
}
