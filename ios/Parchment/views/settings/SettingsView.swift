import SwiftUI

struct SettingsView: View {
    @Bindable private var router = Router.shared
    @Environment(\.dismiss) private var dismiss
    @State private var query = SettingsView.initialQuery
    @State private var searchEntries: [SettingsSearchEntry] = []

    private let auth = AuthStore.shared

    var body: some View {
        NavigationStack(path: $router.settingsPath) {
            Form {
                if query.trimmingCharacters(in: .whitespaces).isEmpty {
                    pages
                } else {
                    results
                }
            }
            .navigationTitle("settings.title")
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always),
                        prompt: Text("settings.search.placeholder"))
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(role: .close) { dismiss() }
                }
            }
            .navigationDestination(for: AppRoute.self) { route in
                SettingsRouteView(route: route)
            }
            .task(id: auth.permissions) {
                searchEntries = SettingsSearch.entries(
                    BasemapStyleService.shared.settingsIndex(), granted: auth.permissions, translate: { Localized.string($0) }
                )
            }
        }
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
                        SettingsPageRow(title: LocalizedStringKey(page.titleKey), subtitle: subtitle(of: page),
                                        systemImage: page.systemImage, color: page.color)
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
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: entry.title)
                            Text(verbatim: entry.subtitle)
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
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
                Text(verbatim: me?.name ?? "Ferdinand Magellan")
                    .font(.headline)
                Text(verbatim: me?.email ?? "magellan@parchment.app")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .redacted(reason: me == nil ? .placeholder : [])
        }
        .padding(.vertical, 4)
    }
}
