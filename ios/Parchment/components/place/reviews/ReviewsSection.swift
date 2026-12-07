import SwiftUI

/// The Reviews tab, reading only, as `ReviewsSection.vue` with `expanded`.
struct ReviewsSection: View {
    let place: Place

    @Environment(\.locale) private var locale
    @Environment(\.openInApp) private var openInApp

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: "place.reviews.title")
            PlaceSection {
                summary
                if place.reviews.isEmpty {
                    Text("place.reviews.empty").foregroundStyle(.secondary).frame(minHeight: 44)
                }
                ForEach(Array(place.reviews.enumerated()), id: \.offset) { _, review in
                    reviewView(review).padding(.vertical, 4)
                }
                if let mangrove = SafeHref.url(place.sources.first { $0.id == "mangrove" }?.url) {
                    Button { openInApp(mangrove) } label: {
                        Label("place.reviews.writeOnMangrove", systemImage: "square.and.pencil")
                            .foregroundStyle(.tint)
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    @ViewBuilder
    private var summary: some View {
        if let rating = place.ratings?.rating.value {
            HStack(spacing: 12) {
                Text((rating * 5).formatted(.number.precision(.fractionLength(1)).locale(locale)))
                    .font(.largeTitle.bold())
                    .fontDesign(.rounded)
                    .monospacedDigit()
                VStack(alignment: .leading, spacing: 2) {
                    StarRating(rating: rating)
                    if let count = place.ratings?.reviewCount?.value, count > 0 {
                        Text(verbatim: t("place.reviews.ratings", count: Int(count)))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
    }

    private func reviewView(_ review: AttributedValue<Review>) -> some View {
        let value = review.value
        return VStack(alignment: .leading, spacing: 6) {
            if value.rating != nil || value.authorName != nil {
                HStack(spacing: 8) {
                    if let rating = value.rating { StarRating(rating: rating, size: 12) }
                    if let author = value.authorName { Text(verbatim: author).fontWeight(.medium) }
                }
                .font(.caption)
            }
            Text(verbatim: value.text)
            HStack(spacing: 8) {
                if let source = place.sources.first(where: { $0.id == review.sourceId })?.name { Text(verbatim: source) }
                if let date = value.createdAt.flatMap(Self.date) {
                    Text(date, format: .relative(presentation: .named).locale(locale))
                }
                if let helpful = value.helpfulCount, helpful > 0 {
                    HStack(spacing: 4) {
                        Image(systemName: "hand.thumbsup")
                        Text(Int(helpful), format: .number.locale(locale))
                    }
                }
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
        }
    }

    private static func date(_ text: String) -> Date? {
        (try? Date(text, strategy: .iso8601))
            ?? (try? Date(text, strategy: Date.ISO8601FormatStyle(includingFractionalSeconds: true)))
            ?? (try? Date(text, strategy: .iso8601.year().month().day()))
    }
}
