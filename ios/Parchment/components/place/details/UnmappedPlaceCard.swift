import ParchmentKit
import SwiftUI

/// `UnmappedPlaceCard.vue`: a place Ask found on the web that OpenStreetMap doesn't have yet. Add to map and Tell
/// mappers join once the apps can edit the map.
struct UnmappedPlaceCard: View {
    let place: Place

    var body: some View {
        if let unmapped = place.unmapped, place.externalIds["osm"] == nil, place.geometry != nil {
            let site = place.sources.first?.name ?? ""
            let former = unmapped["replaces"]?["formerName"]?.stringValue
            VStack(alignment: .leading, spacing: 4) {
                Text(unmapped["opensSoon"]?.boolValue == true ? "place.unmapped.opensSoonTitle" : "place.unmapped.title")
                    .font(.headline)
                Text(verbatim: former.map { t("place.unmapped.replacesDescription", ["site": site, "former": $0]) }
                    ?? t("place.unmapped.description", ["site": site]))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 12, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(Color(.separator), style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
            }
        }
    }
}
