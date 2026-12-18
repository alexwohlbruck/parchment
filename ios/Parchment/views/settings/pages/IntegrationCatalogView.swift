import ParchmentKit
import SwiftUI

/// Settings → Integrations and System integrations, as `IntegrationCatalog.vue` at one scope: search, filters, sort,
/// each integration's status, and its editor.
struct IntegrationCatalogView: View {
    @Environment(Router.self) private var router
    let scope: IntegrationScope
    var capability: String?
    var focus: String?
    /// Leads the list, as onboarding's header does.
    var header: AnyView?
    /// Listed first, in the order the filters leave them.
    var pinned: (String) -> Bool = { _ in false }

    @State private var definitions: [IntegrationDefinition] = []
    @State private var records: [ConfiguredIntegration] = []
    @State private var loadState = LoadState.loading
    @State private var filters = IntegrationFilters()
    @State private var editing: IntegrationEntry?
    @State private var needsSetup = false
    @State private var browser: BrowserPage?

    private let auth = AuthStore.shared
    private let store = IntegrationsStore.shared
    private let service = SettingsBackends.integrations

    private var scoped: [IntegrationEntry] {
        IntegrationCatalog.entries(definitions, records: records).filter { $0.scope == scope }
    }

    private var shown: [IntegrationEntry] {
        let entries = IntegrationCatalog.apply(filters, to: scoped) { t("settings.integrations.descriptions.\($0.id)") }
        return entries.filter { pinned($0.integration.id) } + entries.filter { !pinned($0.integration.id) }
    }

    private var canConfigure: Bool { AdminAccess.canConfigure(scope, granted: auth.permissions) }

    private var degradedNames: [String] {
        Array(Set(scoped.filter { $0.record != nil && store.isDegraded($0.integration.id) }.map(\.integration.name))).sorted()
    }

    var body: some View {
        GroupedList {
            if let header {
                Section { header }.listRowBackground(Color.clear)
            }
            if !degradedNames.isEmpty {
                Section { degradedBanner }
            }
            Section {
                if loadState != .loaded {
                    LoadStateRow(state: loadState, retry: load)
                } else if shown.isEmpty {
                    Text(filters.isActive ? "settings.integrations.noResults" : "settings.integrations.noAvailable")
                        .foregroundStyle(.secondary)
                }
                ForEach(shown) { entry in
                    Button { open(entry) } label: { IntegrationRow(entry: entry, status: IntegrationCatalog.status(entry, degraded: store.degraded)) }
                        .tint(.primary)
                        .disabled(!canConfigure)
                }
            }
        }
        .navigationTitle(scope == .system ? "settings.system-integrations.title" : "settings.integrations.title")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $filters.query, prompt: Text("settings.integrations.searchPlaceholder"))
        .toolbar {
            BarItem(placement: .topBarTrailing) {
                filterMenu
                sortMenu
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(item: $editing) { entry in
            IntegrationEditor(entry: entry, saved: load)
        }
        .alert("settings.integrations.scheme.setupRequired", isPresented: $needsSetup) {
            Button("general.cancel", role: .cancel) {}
            Button("settings.integrations.scheme.setupRequiredAction") { router.push(.account(section: "identity")) }
        }
        .fullScreenCover(item: $browser, onDismiss: { Task { await load() } }) { SafariView(url: $0.url).ignoresSafeArea() }
    }

    private var degradedBanner: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: t("settings.integrations.degraded.bannerTitle", ["names": degradedNames.joined(separator: ", ")],
                                 count: degradedNames.count))
                    .font(.subheadline.weight(.semibold))
                Text(verbatim: t("settings.integrations.degraded.bannerBody", count: degradedNames.count))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        } icon: {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
        }
    }

    private var filterMenu: some View {
        Menu {
            let capabilities = IntegrationCatalog.capabilities(scoped) { t("settings.integrations.capabilities.\($0)") }
            Menu {
                ForEach(capabilities, id: \.self) { id in
                    Toggle(isOn: Binding(get: { filters.capabilities.contains(id) }, set: { _ in filters.toggleCapability(id) })) {
                        Text(verbatim: t("settings.integrations.capabilities.\(id)"))
                    }
                }
            } label: {
                Label("settings.integrations.capabilities.title", systemImage: "puzzlepiece.extension")
            }
            ForEach(IntegrationFilters.Group.allCases, id: \.self) { group in
                Menu {
                    ForEach(IntegrationFilters.options[group] ?? [], id: \.self) { value in
                        Toggle(isOn: Binding(get: { filters.value(group) == value }, set: { _ in filters.toggle(group, value) })) {
                            Text(verbatim: t("settings.integrations.filter.\(Self.label(value))"))
                        }
                    }
                } label: {
                    Label(t("settings.integrations.filter.\(group.rawValue)"), systemImage: Self.icon(group))
                }
            }
            if filters.count > 0 {
                Divider()
                Button("settings.integrations.filter.reset", systemImage: "xmark", role: .destructive) { filters.clear() }
            }
        } label: {
            Label("settings.integrations.filter.label",
                  systemImage: filters.count > 0 ? "line.3.horizontal.decrease.circle.fill" : "line.3.horizontal.decrease.circle")
        }
        .menuActionDismissBehavior(.disabled)
    }

    private var sortMenu: some View {
        Menu {
            ForEach(IntegrationFilters.SortField.allCases, id: \.self) { field in
                Button { filters.pickSort(field) } label: {
                    if filters.sort == field {
                        Label(t("settings.integrations.sort.\(field.rawValue)"),
                              systemImage: filters.ascending ? "chevron.up" : "chevron.down")
                    } else {
                        Text(verbatim: t("settings.integrations.sort.\(field.rawValue)"))
                    }
                }
            }
        } label: {
            Label("settings.integrations.sort.label", systemImage: "arrow.up.arrow.down")
        }
    }

    private static func label(_ value: String) -> String {
        switch value {
        case "server": "serverManaged"
        case "e2ee": "endToEnd"
        default: value
        }
    }

    private static func icon(_ group: IntegrationFilters.Group) -> String {
        switch group {
        case .cost: "dollarsign.circle"
        case .hosting: "cloud"
        case .status: "link"
        case .encryption: "checkmark.shield"
        }
    }

    private func open(_ entry: IntegrationEntry) {
        if entry.integration.isOAuth, entry.record == nil {
            let origin = ServerPreset.webOrigin(for: ServerStore.shared.selected)
            var components = URLComponents(url: origin.appending(path: "settings/integrations"), resolvingAgainstBaseURL: false)
            components?.queryItems = [URLQueryItem(name: "integration", value: entry.integration.id)]
            if let url = components?.url { browser = BrowserPage(url: url) }
            return
        }
        if entry.integration.scheme == "user-e2ee", IdentityStore.shared.status != .ready {
            needsSetup = true
            return
        }
        editing = entry
    }

    private func load() async {
        if definitions.isEmpty { loadState = .loading }
        do {
            async let available = service.available()
            async let configured = service.configured()
            (definitions, records) = try await (available, configured)
            store.update(records)
            loadState = .loaded
            seedFromRoute()
            #if DEBUG
            if let id = LaunchOptions.settingsSheet?.split(separator: ":").last, editing == nil,
               let entry = scoped.first(where: { $0.integration.id == id }) {
                await LaunchOptions.settle()
                editing = entry
            }
            #endif
        } catch {
            loadState = definitions.isEmpty ? .failed : .loaded
        }
    }

    /// `?capability=` and `?integration=`, applied once the catalog is known.
    private func seedFromRoute() {
        if let capability, filters.capabilities.isEmpty { filters.capabilities = capability.split(separator: ",").map(String.init) }
        if let focus, filters.query.isEmpty, let name = definitions.first(where: { $0.id == focus })?.name { filters.query = name }
    }
}

/// An integration's row: its colour tile, name, description and status.
struct IntegrationRow: View {
    let entry: IntegrationEntry
    let status: IntegrationStatus

    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        HStack(spacing: 12) {
            IntegrationTile(integration: entry.integration, size: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: entry.integration.name)
                Text(verbatim: subtitle)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
            }
            Spacer(minLength: 8)
            Text(statusKey)
                .font(.footnote)
                .foregroundStyle(status == .degraded ? Color.orange : status == .connected ? Color.secondary : Color(.tertiaryLabel))
        }
        .opacity(isEnabled ? 1 : 0.5)
    }

    private var subtitle: String {
        var parts = [t("settings.integrations.descriptions.\(entry.integration.id)")]
        if entry.integration.paid == true { parts.append(t("settings.integrations.filter.paid")) }
        if entry.integration.cloud == true { parts.append(t("settings.integrations.filter.cloud")) }
        return parts.joined(separator: " · ")
    }

    private var statusKey: LocalizedStringKey {
        switch status {
        case .notConnected: "settings.integrations.filter.notConnected"
        case .disabled: "settings.integrations.filter.disabled"
        case .degraded: "settings.integrations.degraded.label"
        case .connected: "settings.integrations.filter.connected"
        }
    }
}

/// The integration's initial on its colour, standing in for the web's brand glyphs.
struct IntegrationTile: View {
    let integration: IntegrationDefinition
    var size: CGFloat = 40

    var body: some View {
        RoundedRectangle(cornerRadius: size * 0.24, style: .continuous)
            .fill(color.gradient)
            .frame(width: size, height: size)
            .overlay {
                AsyncImage(url: integration.iconURL(server: ServerStore.shared.selected)) { phase in
                    if let image = phase.image {
                        image.renderingMode(.template).resizable().scaledToFit().padding(size * 0.22)
                    } else {
                        Text(verbatim: String(integration.name.prefix(1)).uppercased())
                            .font(.system(size: size * 0.45, weight: .semibold, design: .rounded))
                    }
                }
                .foregroundStyle(.white)
            }
            .accessibilityHidden(true)
    }

    private var color: Color {
        guard let css = integration.color.flatMap(CSSColor.init) else { return Theme.primary }
        return Color(red: css.red, green: css.green, blue: css.blue)
    }
}
