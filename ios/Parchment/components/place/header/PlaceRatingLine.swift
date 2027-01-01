import ParchmentKit
import SwiftUI

/// The rating and how many gave it, on one line. Hours and distance are in the header above.
struct PlaceRatingLine: View {
    let place: Place

    @Environment(\.locale) private var locale

    var body: some View {
        if let rating = place.ratings?.rating.value {
            let count = Int(place.ratings?.reviewCount?.value ?? 0)
            HStack(spacing: 4) {
                Image(systemName: "star.fill").foregroundStyle(.orange)
                Text((rating * 5).formatted(.number.precision(.fractionLength(1)).locale(locale))).fontWeight(.semibold)
                if count > 0 {
                    Text(verbatim: "· " + t("place.reviews.ratings", count: count)).foregroundStyle(.secondary)
                }
            }
            .font(.subheadline)
            .accessibilityElement(children: .combine)
        }
    }
}
