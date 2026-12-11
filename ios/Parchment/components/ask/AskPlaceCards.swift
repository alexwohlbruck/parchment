import ParchmentKit
import SwiftUI

/// The cited places as an inset card: each place's row, the reason, and up to two review quotes.
struct AskPlaceCards: View {
    let citations: [AskCitation]
    @Binding var browsing: URL?

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(citations.enumerated()), id: \.offset) { index, citation in
                if index > 0 { Divider().padding(.leading, 60) }
                VStack(alignment: .leading, spacing: 6) {
                    PlaceRow(place: citation.place)
                    if !citation.reason.isEmpty {
                        Text(verbatim: citation.reason)
                            .font(.subheadline)
                            .padding(.leading, 48)
                    }
                    ForEach(Array((citation.reviews ?? []).prefix(2).enumerated()), id: \.offset) { _, review in
                        quote(review, place: citation.place)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
            }
        }
        .background(.background.secondary, in: .rect(cornerRadius: 16, style: .continuous))
    }

    @ViewBuilder
    private func quote(_ review: AttributedValue<Review>, place: Place) -> some View {
        let url = review.value.url.flatMap(URL.init(string:)).flatMap { ["http", "https"].contains($0.scheme ?? "") ? $0 : nil }
        Button {
            browsing = url
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: "\u{201C}\(review.value.text)\u{201D}")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                Text(verbatim: attribution(review, place: place))
                    .font(.caption)
                    .foregroundStyle(.tertiary)
            }
            .padding(.leading, 8)
            .overlay(alignment: .leading) { Rectangle().fill(.separator).frame(width: 2) }
        }
        .buttonStyle(.plain)
        .disabled(url == nil)
        .padding(.leading, 48)
    }

    private func attribution(_ review: AttributedValue<Review>, place: Place) -> String {
        let source = place.sources.first { $0.id == review.sourceId }?.name ?? review.sourceId
        let ago = review.value.createdAt.flatMap { try? Date($0, strategy: .iso8601) }
            .map { $0.formatted(.relative(presentation: .named)) }
        return [review.value.authorName, source, ago].compactMap { $0?.nilIfEmpty }.joined(separator: " · ")
    }
}
