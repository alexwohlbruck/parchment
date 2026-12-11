import SwiftUI

/// The results' controls, as `SearchFilterChips.vue`: Sort, This area or Near me, Hours and Filters, then a chip
/// for each active filter. A horizontally scrolling row of pull-down buttons, as Apple Maps filters its results.
struct SearchFilterBar: View {
    @Environment(WindowScope.self) private var scope
    var isCategory: Bool

    @Environment(\.locale) private var locale
    @State private var isHoursOpen = false
    @State private var longList: SearchFilter?

    @Environment(SearchStore.self) private var store
    private var service: SearchResultsService { scope.searchResults }
    @Environment(MapStore.self) private var map

    /// Past this many options a submenu becomes a searchable sheet, since menus can't search.
    private static let menuOptionLimit = 15

    private var filters: [SearchFilter] { store.filters.filter { $0.kind != .custom } }
    private var hours: HoursFilter? { HoursFilter(store.filterValues[SearchFilters.hoursId]?.string) }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ScrollView(.horizontal) {
                HStack(spacing: 6) {
                    sortMenu
                    if map.engine?.userLocation != nil { contextButton }
                    hoursButton
                    if !filters.isEmpty { filtersMenu }
                }
                .padding(.vertical, 6)
                .padding(.trailing, 16)
            }
            .scrollIndicators(.hidden)
            if !activeChips.isEmpty { chipsRow }
        }
        .buttonStyle(.bordered)
        .buttonBorderShape(.capsule)
        .controlSize(.small)
        .tint(.primary)
        .sheet(isPresented: $isHoursOpen) { HoursFilterSheet() }
        .sheet(item: $longList) { filter in OptionListSheet(filter: filter) }
    }

    // MARK: Controls

    private var sortMenu: some View {
        Menu {
            Picker("search.sort.title", selection: Binding(get: { store.sort }, set: { service.setSort($0) })) {
                ForEach(sorts, id: \.self) { sort in Text(sort.label(locale: locale)).tag(sort) }
            }
            .pickerStyle(.inline)
        } label: {
            Label(store.sort.label(locale: locale), systemImage: "arrow.up.arrow.down")
        }
    }

    /// A sort that stops being available stays listed while it's selected, as on the web.
    private var sorts: [SearchSort] {
        SearchSort.allCases.filter { store.availableSorts.contains($0) || $0 == store.sort }
    }

    private var contextButton: some View {
        Button {
            service.setContext(store.context == .map ? .nearby : .map)
        } label: {
            store.context == .map
                ? Label("search.context.thisArea", systemImage: "map")
                : Label("search.context.nearMe", systemImage: "location.fill")
        }
    }

    private var hoursButton: some View {
        Button { isHoursOpen = true } label: {
            Label {
                Text(verbatim: hours?.label(locale: locale) ?? String(localized: "search.hours.label"))
            } icon: {
                Image(systemName: "clock")
            }
        }
        .tint(hours == nil ? .primary : Theme.primary)
    }

    private var filtersMenu: some View {
        let count = SearchFilters.activeCount(filters: store.filters, values: store.filterValues)
        return Menu {
            ForEach(filters) { filter in filterItem(filter) }
        } label: {
            Label("search.filters.title", systemImage: "line.3.horizontal.decrease")
        }
        .menuActionDismissBehavior(.disabled)
        .overlay(alignment: .topTrailing) {
            if count > 0 {
                Text(count.formatted())
                    .font(.caption2.weight(.bold))
                    .monospacedDigit()
                    .foregroundStyle(.white)
                    .padding(.horizontal, 5)
                    .frame(minWidth: 16, minHeight: 16)
                    .background(.tint, in: .capsule)
                    .tint(Theme.primary)
                    .offset(x: 4, y: -4)
                    .accessibilityHidden(true)
            }
        }
        .accessibilityValue(count > 0 ? Text(count.formatted()) : Text(verbatim: ""))
    }

    @ViewBuilder
    private func filterItem(_ filter: SearchFilter) -> some View {
        let value = filter.value(in: store.filterValues)
        switch filter.kind {
        case .toggle:
            Toggle(filter.label, isOn: Binding(get: { value?.bool ?? false }, set: { service.setFilter(filter.id, $0 ? .bool(true) : nil) }))
        case .select, .multiSelect:
            let active = filter.isActive(value)
            if filter.options.count > Self.menuOptionLimit {
                Button { longList = filter } label: { optionLabel(filter.label, checked: active) }
            } else {
                Menu {
                    ForEach(filter.options) { option in
                        Button { Self.pick(option, in: filter, value: value, service: service) } label: {
                            optionLabel(option.label, checked: Self.isSelected(option, value: value))
                        }
                    }
                } label: {
                    optionLabel(filter.label, checked: active)
                }
                .menuActionDismissBehavior(.disabled)
            }
        case .custom:
            EmptyView()
        }
    }

    private func optionLabel(_ text: String, checked: Bool) -> some View {
        Group {
            if checked { Label(text, systemImage: "checkmark") } else { Text(text) }
        }
    }

    static func isSelected(_ option: SearchFilter.Option, value: FilterValue?) -> Bool {
        value?.string == option.value || value?.strings.contains(option.value) == true
    }

    /// A select's option sets it, or clears it if already chosen; a multi-select's toggles.
    static func pick(_ option: SearchFilter.Option, in filter: SearchFilter, value: FilterValue?, service: SearchResultsService) {
        if filter.kind == .multiSelect {
            var values = value?.strings ?? []
            if let index = values.firstIndex(of: option.value) { values.remove(at: index) } else { values.append(option.value) }
            service.setFilter(filter.id, values.isEmpty ? nil : .strings(values))
        } else {
            service.setFilter(filter.id, value?.string == option.value ? nil : .string(option.value))
        }
    }

    // MARK: Active chips

    private struct Chip: Identifiable {
        var id: String
        var label: String
        var remove: () -> Void
    }

    private var activeChips: [Chip] {
        filters.flatMap { filter -> [Chip] in
            let value = filter.value(in: store.filterValues)
            guard filter.isActive(value), let value else { return [] }
            switch filter.kind {
            case .toggle:
                return [Chip(id: filter.id, label: filter.label) { service.setFilter(filter.id, nil) }]
            case .select:
                let option = filter.options.first { $0.value == value.string }?.label ?? value.string ?? ""
                return [Chip(id: filter.id, label: "\(filter.label): \(option)") { service.setFilter(filter.id, nil) }]
            case .multiSelect:
                return value.strings.map { picked in
                    let label = filter.options.first { $0.value == picked }?.label ?? picked
                    return Chip(id: "\(filter.id)=\(picked)", label: label) {
                        let rest = value.strings.filter { $0 != picked }
                        service.setFilter(filter.id, rest.isEmpty ? nil : .strings(rest))
                    }
                }
            case .custom:
                return []
            }
        }
    }

    private var chipsRow: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 6) {
                ForEach(activeChips) { chip in
                    Button(action: chip.remove) {
                        HStack(spacing: 4) {
                            Text(verbatim: chip.label)
                            Image(systemName: "xmark").font(.caption2.weight(.semibold))
                        }
                    }
                }
                Button("search.filters.clearAll") { service.clearFilters() }
                    .buttonStyle(.borderless)
                    .foregroundStyle(.secondary)
            }
            .padding(.trailing, 16)
        }
        .scrollIndicators(.hidden)
    }
}

/// A filter's options in a searchable list, for option lists too long for a menu.
private struct OptionListSheet: View {
    @Environment(WindowScope.self) private var scope
    let filter: SearchFilter

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    @Environment(SearchStore.self) private var store
    private var service: SearchResultsService { scope.searchResults }

    var body: some View {
        NavigationStack {
            List(options) { option in
                let value = filter.value(in: store.filterValues)
                Button {
                    SearchFilterBar.pick(option, in: filter, value: value, service: service)
                } label: {
                    HStack {
                        Text(option.label)
                        Spacer()
                        if SearchFilterBar.isSelected(option, value: value) {
                            Image(systemName: "checkmark").foregroundStyle(Theme.primary)
                        }
                    }
                }
                .tint(.primary)
            }
            .searchable(text: $query)
            .navigationTitle(filter.label)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(role: .close) { dismiss() }
                }
            }
        }
    }

    private var options: [SearchFilter.Option] {
        let query = query.trimmingCharacters(in: .whitespaces)
        return query.isEmpty ? filter.options : filter.options.filter { $0.label.localizedCaseInsensitiveContains(query) }
    }
}
