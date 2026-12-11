import Foundation
import ParchmentKit

/// One row of the catalog: a stored record at its scope, or a scope the integration still offers unconfigured.
nonisolated struct IntegrationEntry: Hashable, Sendable, Identifiable {
    var integration: IntegrationDefinition
    var scope: IntegrationScope
    var record: ConfiguredIntegration?

    var id: String { record?.id ?? "\(integration.id):\(scope.rawValue)" }
}

nonisolated enum IntegrationStatus: Equatable {
    case notConnected, disabled, degraded, connected
}

/// The catalog's filters, as `useIntegrationFilters.ts`. Capabilities combine; every other group holds one value.
nonisolated struct IntegrationFilters: Equatable {
    enum Group: String, CaseIterable { case cost, hosting, status, encryption }
    enum SortField: String, CaseIterable { case popularity, alphabetical, dateModified }

    var query = ""
    var capabilities: [String] = []
    var cost: String?
    var hosting: String?
    var status: String?
    var encryption: String?
    var sort = SortField.alphabetical
    var ascending = true

    static let options: [Group: [String]] = [
        .cost: ["free", "paid"], .hosting: ["cloud", "selfHosted"],
        .status: ["connected", "notConnected"], .encryption: ["server", "e2ee"],
    ]

    func value(_ group: Group) -> String? {
        switch group {
        case .cost: cost
        case .hosting: hosting
        case .status: status
        case .encryption: encryption
        }
    }

    /// Picking the selected value clears the group; another value replaces it.
    mutating func toggle(_ group: Group, _ value: String) {
        let next = self.value(group) == value ? nil : value
        switch group {
        case .cost: cost = next
        case .hosting: hosting = next
        case .status: status = next
        case .encryption: encryption = next
        }
    }

    mutating func toggleCapability(_ id: String) {
        if let index = capabilities.firstIndex(of: id) { capabilities.remove(at: index) } else { capabilities.append(id) }
    }

    /// A second pick of the current field flips the direction.
    mutating func pickSort(_ field: SortField) {
        if sort == field { ascending.toggle() } else { sort = field; ascending = true }
    }

    mutating func clear() {
        capabilities = []
        cost = nil; hosting = nil; status = nil; encryption = nil
    }

    var count: Int { capabilities.count + Group.allCases.filter { value($0) != nil }.count }
    var isActive: Bool { count > 0 || !query.trimmed.isEmpty }
}

nonisolated enum IntegrationCatalog {
    /// `allIntegrations`: one entry per record, plus one per scope still open, in the server's order.
    static func entries(_ definitions: [IntegrationDefinition], records: [ConfiguredIntegration]) -> [IntegrationEntry] {
        definitions.flatMap { integration in
            let configured = records.filter { $0.integrationId == integration.id }
                .map { IntegrationEntry(integration: integration, scope: scope(of: $0, in: integration), record: $0) }
            let open = integration.scope.filter { scope in !configured.contains { $0.scope == scope } }
                .map { IntegrationEntry(integration: integration, scope: $0, record: nil) }
            return configured + open
        }
    }

    /// `recordScope`: only an integration offered at both scopes needs the record to say.
    static func scope(of record: ConfiguredIntegration, in integration: IntegrationDefinition) -> IntegrationScope {
        if integration.scope.count == 1 { return integration.scope[0] }
        return record.userId == nil ? .system : .user
    }

    /// The capabilities offered at a scope, sorted by their label.
    static func capabilities(_ entries: [IntegrationEntry], label: (String) -> String) -> [String] {
        Array(Set(entries.flatMap(\.integration.capabilities))).sorted { label($0).localizedCompare(label($1)) == .orderedAscending }
    }

    static func status(_ entry: IntegrationEntry, degraded: Set<String>) -> IntegrationStatus {
        guard let record = entry.record else { return .notConnected }
        let caps = entry.integration.capabilities
        if !caps.isEmpty, !caps.contains(where: record.isActive) { return .disabled }
        return degraded.contains(entry.integration.id) ? .degraded : .connected
    }

    static func apply(_ filters: IntegrationFilters, to entries: [IntegrationEntry], describe: (IntegrationDefinition) -> String) -> [IntegrationEntry] {
        var items = entries.filter { entry in
            let integration = entry.integration
            let schemes = integration.supportedSchemes ?? ["server-key"]
            return filters.capabilities.allSatisfy(integration.capabilities.contains)
                && filters.cost.map { ($0 == "paid") == (integration.paid ?? false) } ?? true
                && filters.hosting.map { ($0 == "cloud") == (integration.cloud ?? false) } ?? true
                && filters.status.map { ($0 == "connected") == (entry.record != nil) } ?? true
                && filters.encryption.map { schemes.contains($0 == "e2ee" ? "user-e2ee" : "server-key") } ?? true
                && matches(filters.query, integration.name + " " + describe(integration))
        }
        switch filters.sort {
        case .alphabetical:
            items.sort { $0.integration.name.localizedCompare($1.integration.name) == .orderedAscending }
            if !filters.ascending { items.reverse() }
        case .dateModified:
            items.sort { ($0.record?.updatedAt ?? "") > ($1.record?.updatedAt ?? "") }
            if !filters.ascending { items.reverse() }
        case .popularity:
            if !filters.ascending { items.reverse() }
        }
        return items
    }

    /// Every word of the query in the text, ignoring case and accents.
    static func matches(_ query: String, _ text: String) -> Bool {
        let fold = { (s: String) in s.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil) }
        let haystack = fold(text)
        return fold(query).split(whereSeparator: \.isWhitespace).allSatisfy { haystack.contains($0) }
    }
}
