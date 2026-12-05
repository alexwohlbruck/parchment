import SwiftUI

struct SettingsView: View {
    @Bindable private var router = Router.shared
    @Environment(\.dismiss) private var dismiss

    private let auth = AuthStore.shared

    var body: some View {
        NavigationStack(path: $router.settingsPath) {
            Form {
                Section {
                    NavigationLink(value: AppRoute.account) { profile }
                }

                let groups = SettingsIndex.groups(granted: auth.permissions)
                ForEach(groups, id: \.titleKey) { group in
                    Section {
                        ForEach(group.pages.filter { $0.route != .account }, id: \.route) { page in
                            NavigationLink(value: page.route) {
                                SettingsItem(title: LocalizedStringKey(page.titleKey), subtitle: subtitle(of: page),
                                             systemImage: page.systemImage, color: page.color) {
                                    EmptyView()
                                }
                            }
                        }
                    } header: {
                        if let titleKey = group.titleKey { Text(LocalizedStringKey(titleKey)) }
                    } footer: {
                        if group == groups.last { Text(verbatim: "\(AppInfo.name) \(AppInfo.version)") }
                    }
                }
            }
            .navigationTitle("settings.title")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(role: .close) { dismiss() }
                }
            }
            .navigationDestination(for: AppRoute.self) { route in
                SettingsRouteView(route: route)
            }
        }
    }

    private func subtitle(of page: SettingsPageDef) -> String? {
        SettingsIndex.subtitle(
            sections: page.sectionKeys.map { String(localized: String.LocalizationValue($0)) },
            pageTitle: String(localized: String.LocalizationValue(page.titleKey))
        )
    }

    /// Read-only for now. Shows a placeholder until the profile loads.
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
