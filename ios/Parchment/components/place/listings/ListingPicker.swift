import ParchmentKit
import SwiftUI

/// `ListingPicker.vue`: search the provider's listings near the place, paste its page, or say the place isn't there.
struct ListingPicker: View {
    let placeId: String
    let placeName: String?
    let listing: ProviderListing
    let onSaved: () async -> Void

    @State private var query = ""
    @State private var pasted = ""
    @State private var candidates: [ListingSummary] = []
    @State private var loading = false
    /// The id being saved, `""` for none.
    @State private var saving: String?
    @Environment(\.dismiss) private var dismiss
    @Environment(\.locale) private var locale

    private var providerName: String { ListingProviders.name(listing.provider) }
    private var currentId: String? { listing.listing?.id }
    private var cleared: Bool { listing.confirmed && currentId == nil }

    /// The current listing stays pickable even when the search no longer returns it.
    private var options: [ListingSummary] {
        guard let current = listing.listing, !candidates.contains(where: { $0.id == current.id }) else { return candidates }
        return [current] + candidates
    }

    private var pastedId: String? {
        guard let provider = VenueProvider(rawValue: listing.provider), !pasted.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
        return VenuePages.parse(provider, pasted)
    }

    private var pasteInvalid: Bool { !pasted.trimmingCharacters(in: .whitespaces).isEmpty && pastedId == nil }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    if listing.acceptsUrl { pasteRow }
                } footer: {
                    Text("place.listings.pickerDescription")
                }
                Section {
                    if loading && options.isEmpty {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if options.isEmpty && listing.searchable && !listing.acceptsUrl {
                        Text("place.listings.noCandidates").foregroundStyle(.secondary)
                    }
                    ForEach(options) { candidate in
                        choiceRow(id: candidate.id, checked: candidate.id == currentId) {
                            Text(verbatim: candidate.name ?? candidate.id)
                            if let detail = detail(candidate) { Text(verbatim: detail).font(.footnote).foregroundStyle(.secondary) }
                        }
                    }
                    choiceRow(id: nil, checked: cleared) {
                        Text(verbatim: t("place.listings.noneOption", ["provider": providerName]))
                    }
                }
            }
            .environment(\.defaultMinListRowHeight, 44)
            .navigationTitle(Text(verbatim: t("place.listings.pickerTitle", ["provider": providerName])))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(role: .cancel) { dismiss() } } }
            .modifier(SearchableIf(enabled: listing.searchable, text: $query, prompt: t("place.listings.search", ["provider": providerName])))
            .disabled(saving != nil)
        }
        .presentationDetents([.medium, .large])
        .task(id: query) { await search() }
        .onAppear { query = placeName ?? "" }
    }

    private var pasteRow: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                TextField(t("place.listings.pasteUrl", ["provider": providerName]), text: $pasted)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit { if let pastedId { choose(pastedId) } }
                if saving != nil && saving == pastedId {
                    ProgressView()
                } else {
                    Button("place.listings.save") { if let pastedId { choose(pastedId) } }
                        .disabled(pastedId == nil)
                        .buttonStyle(.borderless)
                }
            }
            if pasteInvalid {
                Text(verbatim: t("place.listings.invalidUrl", ["provider": providerName])).font(.footnote).foregroundStyle(.red)
            }
        }
    }

    private func choiceRow<Label: View>(id: String?, checked: Bool, @ViewBuilder label: () -> Label) -> some View {
        Button { choose(id) } label: {
            HStack {
                VStack(alignment: .leading, spacing: 1) { label() }.lineLimit(1)
                Spacer()
                if saving == (id ?? "") {
                    ProgressView()
                } else if checked {
                    Image(systemName: "checkmark").fontWeight(.semibold).foregroundStyle(Theme.primary)
                }
            }
            .contentShape(.rect)
        }
        .tint(.primary)
    }

    private func detail(_ candidate: ListingSummary) -> String? {
        let distance = candidate.distance.map { DistanceFormat.format(meters: $0, units: AppStore.shared.unitSystem, locale: locale) }
        return [candidate.address, distance].compactMap { $0?.nilIfEmpty }.joined(separator: " · ").nilIfEmpty
    }

    private func search() async {
        guard listing.searchable else { return }
        try? await Task.sleep(for: .milliseconds(300))
        guard !Task.isCancelled else { return }
        loading = true
        let found = (try? await ListingsService.shared.candidates(id: placeId, provider: listing.provider, query: query)) ?? []
        guard !Task.isCancelled else { return }
        candidates = found
        loading = false
    }

    private func choose(_ providerPlaceId: String?) {
        saving = providerPlaceId ?? ""
        Task {
            do {
                try await ListingsService.shared.correct(id: placeId, provider: listing.provider, providerPlaceId: providerPlaceId)
                BannerStore.shared.show(t("place.listings.saved"), systemImage: "checkmark.circle.fill")
                dismiss()
                await onSaved()
            } catch {
                BannerStore.shared.show(t("place.listings.failed"), systemImage: "exclamationmark.triangle.fill")
            }
            saving = nil
        }
    }
}

/// `.searchable` only for providers whose listings can be searched.
private struct SearchableIf: ViewModifier {
    let enabled: Bool
    @Binding var text: String
    let prompt: String

    func body(content: Content) -> some View {
        if enabled {
            content.searchable(text: $text, placement: .navigationBarDrawer(displayMode: .always), prompt: Text(verbatim: prompt))
        } else {
            content
        }
    }
}
