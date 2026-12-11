import ParchmentKit
import SwiftUI

/// `PlaceListings.vue`: which business listing on each provider the place is matched to, for accounts that may correct it.
struct PlaceListings: View {
    let place: Place
    /// Refetches the place once a correction is saved.
    let onSaved: () async -> Void

    @State private var listings: [ProviderListing] = []
    @State private var editing: ProviderListing?

    /// The account may correct listings and the place can hold them.
    static func isAvailable(for place: Place) -> Bool {
        AuthStore.shared.hasPermission(.only(.placesListingsWrite)) && ListingProviders.placeId(place.externalIds) != nil
    }

    private var placeId: String? { ListingProviders.placeId(place.externalIds) }
    private var loadKey: String? { Self.isAvailable(for: place) ? placeId : nil }

    var body: some View {
        VStack(spacing: 0) {
            if !listings.isEmpty, let placeId {
                PlaceSection(title: "place.listings.title") {
                    ForEach(listings) { row($0) }
                }
                .sheet(item: $editing) { listing in
                    ListingPicker(placeId: placeId, placeName: place.name?.value, listing: listing) {
                        await load()
                        await onSaved()
                    }
                }
            }
        }
        .task(id: loadKey) { await load() }
    }

    private func row(_ entry: ProviderListing) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 1) {
                if let listing = entry.listing {
                    Text(verbatim: ListingProviders.title(id: listing.id, name: listing.name) ?? place.name?.value ?? listing.id)
                    Text(verbatim: [ListingProviders.name(entry.provider), listing.address].compactMap { $0?.nilIfEmpty }.joined(separator: " · "))
                        .font(.footnote).foregroundStyle(.secondary)
                } else {
                    Text(verbatim: ListingProviders.name(entry.provider))
                    Text(entry.confirmed ? "place.listings.notListed" : "place.listings.none").font(.footnote).foregroundStyle(.secondary)
                }
            }
            .lineLimit(1)
            .frame(maxWidth: .infinity, alignment: .leading)
            Button("place.listings.change") { editing = entry }
                .buttonStyle(.borderless)
        }
        .frame(minHeight: 44)
    }

    private func load() async {
        guard let loadKey else { listings = []; return }
        let found = (try? await ListingsService.shared.listings(id: loadKey)) ?? []
        if !Task.isCancelled, self.loadKey == loadKey { listings = found }
    }
}
