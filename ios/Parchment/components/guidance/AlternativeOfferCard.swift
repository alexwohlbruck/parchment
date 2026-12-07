import SwiftUI

/// A better way offered mid-trip (`AlternativeOffer.vue`): what it gains in the big text, the street it takes under it,
/// Switch, and a close button whose ring runs out with the offer.
struct AlternativeOfferCard: View {
    let offer: AlternativeRoutesStore.Offer
    let onAccept: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: headline).font(.headline)
                if let via = offer.via {
                    Text(verbatim: t("guidance.alternatives.via", ["street": via]))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button(action: onAccept) {
                Text("guidance.alternatives.switch").font(.headline).padding(.horizontal, 6).frame(minHeight: 36)
            }
            .buttonStyle(.glassProminent)
            .buttonBorderShape(.capsule)
            .tint(.green)
            Button(action: onDismiss) {
                SwiftUI.TimelineView(.animation) { context in
                    let elapsed = min(1, context.date.timeIntervalSince(offer.shownAt) / AlternativeRoutesStore.offerSeconds)
                    ZStack {
                        Circle().trim(from: elapsed, to: 1)
                            .stroke(.secondary.opacity(0.5), style: StrokeStyle(lineWidth: 2, lineCap: .round))
                            .rotationEffect(.degrees(-90))
                        Image(systemName: "xmark").font(.subheadline.weight(.semibold))
                    }
                    .frame(width: 44, height: 44)
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("guidance.menu.close"))
        }
        .padding(.leading, 16)
        .padding(.trailing, 8)
        .padding(.vertical, 8)
        .glassEffect(.regular, in: .rect(cornerRadius: 26))
    }

    private var headline: String {
        offer.reason == .faster
            ? t("guidance.alternatives.faster", ["duration": DurationFormat.short((offer.saved / 60).rounded() * 60)])
            : t("guidance.alternatives.\(offer.reason.rawValue)")
    }
}
