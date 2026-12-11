import ParchmentKit
import SwiftUI

/// "See all <brand>", opening Search on the brand around this place, as `BrandSeeAllChip.vue`: a grouped row led
/// by the brand's logo.
struct BrandSeeAllChip: View {
    @Environment(Router.self) private var router
    let place: Place

    var body: some View {
        if let brand = Self.brand(place) {
            PlaceSection {
                Button {
                    let center = place.geometry?.value.center
                    router.push(.searchResults(SearchQuery(
                        brandKey: brand.brandKey, brandName: brand.name,
                        lat: center.map { String($0.lat) }, lng: center.map { String($0.lng) }
                    )))
                } label: {
                    HStack(spacing: 12) {
                        ItemIcon("Store", size: .sm, variant: .solid, shape: .circle,
                                 imageURL: brand.logoUrl.flatMap(URL.init(string:)))
                        Text(verbatim: t("place.brand.seeAll", ["name": brand.name])).foregroundStyle(.tint)
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                    }
                    .frame(minHeight: 44)
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
            }
        }
    }

    /// The server's brand, else one read from the tags as `server/src/lib/place/brand.ts` does.
    nonisolated static func brand(_ place: Place) -> PlaceBrand? {
        if let brand = place.brand { return brand }
        let wikidata = place.tags?["brand:wikidata"]?.nilIfEmpty
        let name = place.tags?["brand"]?.nilIfEmpty
        guard wikidata != nil || name != nil else { return nil }
        let key = wikidata ?? "name:" + name!.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            .split(whereSeparator: \.isWhitespace).joined(separator: " ")
        return PlaceBrand(brandKey: key, name: name ?? wikidata!, wikidata: wikidata)
    }
}
