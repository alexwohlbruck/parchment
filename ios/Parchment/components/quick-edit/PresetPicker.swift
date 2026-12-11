import ParchmentKit
import SwiftUI

/// `PresetPicker.vue`: search place types from two letters, with chains below them. Rows only; the caller's list holds
/// them.
struct PresetPicker: View {
    var geometry: String?
    let onSelect: (PresetSummary) -> Void
    let onSelectBrand: (BrandChoice) -> Void

    @State private var query = ""
    @State private var results = PresetSearchResults(results: [], brands: [])
    @State private var searching = false
    @FocusState private var focused: Bool

    private var searchable: Bool { query.trimmingCharacters(in: .whitespaces).count >= 2 }

    var body: some View {
        Section {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                TextField("quickEdit.presetSearchPlaceholder", text: $query)
                    .focused($focused)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                if searching { ProgressView().controlSize(.small) }
            }
            .onAppear {
                focused = true
                #if DEBUG
                if query.isEmpty, let launch = LaunchOptions.expandValue("query") { query = launch }
                #endif
            }
            .task(id: query) { await search() }
            if searchable {
                ForEach(results.results) { preset in
                    Button { onSelect(preset) } label: {
                        HStack(spacing: 12) {
                            PresetIcon(preset: preset)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(verbatim: preset.name).font(.body).foregroundStyle(.primary)
                                Text(verbatim: preset.tags.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" }.joined(separator: " "))
                                    .font(.caption.monospaced()).foregroundStyle(.secondary).lineLimit(1)
                            }
                        }
                    }
                }
                if results.results.isEmpty, results.brands.isEmpty, !searching {
                    Text("quickEdit.presetSearchEmpty").foregroundStyle(.secondary).frame(maxWidth: .infinity)
                }
            }
        }
        .tint(.primary)
        if searchable, !results.brands.isEmpty {
            Section("quickEdit.brand.chainsHeading") {
                ForEach(results.brands, id: \.brand.id) { choice in
                    Button { onSelectBrand(choice) } label: {
                        HStack(spacing: 12) {
                            BrandLogo(url: choice.brand.logoUrl.flatMap(URL.init(string:)), name: choice.brand.name)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(verbatim: choice.brand.name).foregroundStyle(.primary)
                                Text(verbatim: choice.preset.name).font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
        }
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard q.count >= 2 else { return results = PresetSearchResults(results: [], brands: []) }
        try? await Task.sleep(for: .milliseconds(200))
        guard !Task.isCancelled else { return }
        searching = true
        defer { searching = false }
        if let found = try? await QuickEditService.shared.searchPresets(q, geometry: geometry), !Task.isCancelled { results = found }
    }
}
