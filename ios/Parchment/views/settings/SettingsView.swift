import ParchmentKit
import SwiftUI

struct SettingsView: View {
    @Environment(Router.self) private var router
    @Environment(\.dismiss) private var dismiss
    @State private var query = SettingsView.initialQuery
    @State private var searchEntries: [SettingsSearchEntry] = []
    @Environment(\.horizontalSizeClass) private var sizeClass

    private let auth = AuthStore.shared

    var body: some View {
        Group {
            if sizeClass == .regular { split } else { stack }
        }
        .task(id: auth.permissions) {
            searchEntries = SettingsSearch.entries(
                BasemapStyleService.shared.settingsIndex(), granted: auth.permissions, translate: { Localized.string($0) }
            )
        }
    }

    private var stack: some View {
        @Bindable var router = router
        return NavigationStack(path: $router.settingsPath) {
            Form { rootContent }
                .modifier(RootChrome(query: $query, dismiss: dismiss))
                .navigationDestination(for: AppRoute.self) { route in
                    SettingsRouteView(route: route)
                }
        }
    }

    /// The root list beside the selected page, as iPadOS Settings; Account is selected on open (24b). Both columns
    /// stay shown, and Close is the detail's last bar item, at the modal's top-trailing corner.
    private var split: some View {
        NavigationSplitView(columnVisibility: .constant(.all)) {
            List(selection: selection) { rootContent }
                .listStyle(.insetGrouped)
                .modifier(RootChrome(query: $query, dismiss: dismiss, closes: false))
                .toolbar(removing: .sidebarToggle)
        } detail: {
            NavigationStack(path: detailPath) {
                SettingsRouteView(route: selection.wrappedValue ?? .account())
                    .sheetCloseToolbar()
                    .navigationDestination(for: AppRoute.self) { route in
                        SettingsRouteView(route: route).sheetCloseToolbar()
                    }
            }
            .id(selection.wrappedValue)
        }
        .navigationSplitViewStyle(.balanced)
    }

    @ViewBuilder
    private var rootContent: some View {
        if query.trimmingCharacters(in: .whitespaces).isEmpty {
            pages
        } else {
            results
        }
    }

    private var selection: Binding<AppRoute?> {
        Binding(get: { router.settingsPath.first ?? .account() }, set: { router.settingsPath = $0.map { [$0] } ?? [] })
    }

    /// The pages below the selected one.
    private var detailPath: Binding<[AppRoute]> {
        Binding(get: { Array(router.settingsPath.dropFirst()) },
                set: { router.settingsPath = [router.settingsPath.first ?? .account()] + $0 })
    }

    @ViewBuilder
    private var pages: some View {
        Section {
            NavigationLink(value: AppRoute.account()) { profile }
        }

        let groups = SettingsIndex.groups(granted: auth.permissions)
        ForEach(groups, id: \.titleKey) { group in
            Section {
                ForEach(group.pages.filter { $0.route != .account() }, id: \.route) { page in
                    NavigationLink(value: page.route) {
                        SettingsPageRow(title: Text(LocalizedStringKey(page.titleKey)), subtitle: subtitle(of: page),
                                        systemImage: page.systemImage)
                    }
                }
            } header: {
                if let titleKey = group.titleKey { Text(LocalizedStringKey(titleKey)) }
            } footer: {
                if group == groups.last { Text(verbatim: "\(AppInfo.name) \(AppInfo.version)") }
            }
        }
    }

    @ViewBuilder
    private var results: some View {
        let matches = SettingsSearch.search(query, in: searchEntries)
        if matches.isEmpty {
            ContentUnavailableView {
                Label("settings.search.noResults", systemImage: "magnifyingglass")
            }
            .listRowBackground(Color.clear)
        } else {
            Section {
                ForEach(matches, id: \.self) { entry in
                    Button {
                        query = ""
                        router.open(entry.path)
                    } label: {
                        let page = SettingsIndex.page(id: entry.pageId)
                        SettingsPageRow(title: Text(verbatim: entry.title), subtitle: entry.subtitle,
                                        systemImage: page?.systemImage ?? "gearshape")
                    }
                    .tint(.primary)
                }
            }
        }
    }

    private func subtitle(of page: SettingsPageDef) -> String? {
        SettingsIndex.subtitle(
            sections: page.sectionKeys.map { String(localized: String.LocalizationValue($0)) },
            pageTitle: String(localized: String.LocalizationValue(page.titleKey))
        )
    }

    private static var initialQuery: String {
        #if DEBUG
        LaunchOptions.settingsSearch ?? ""
        #else
        ""
        #endif
    }

    /// Shows a placeholder until the profile loads.
    private var profile: some View {
        let me = auth.me
        return HStack(spacing: 14) {
            Avatar(image: auth.picture, initials: me?.initials ?? "", size: 48)
            VStack(alignment: .leading, spacing: 2) {
                (me.map { Text(verbatim: $0.name) } ?? Text.skeleton(words: 2))
                    .font(.headline)
                (me.map { Text(verbatim: $0.email) } ?? Text.skeleton(words: 2))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .redacted(reason: me == nil ? .placeholder : [])
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(me.map { Text(verbatim: "\($0.name), \($0.email)") } ?? Text("settings.account.title"))
    }
}

/// The root list's title, search and Close, the same in the stack and the split view.
private struct RootChrome: ViewModifier {
    @Binding var query: String
    var dismiss: DismissAction
    /// The split view's sidebar leaves Close to the detail column.
    var closes = true

    func body(content: Content) -> some View {
        content
            .navigationTitle("settings.title")
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always),
                        prompt: Text("settings.search.placeholder"))
            .toolbar {
                // The Mac's Settings window closes from its title bar.
                if closes, !AppPlatform.isMac {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button(role: .close) { dismiss() }
                    }
                }
            }
    }
}
