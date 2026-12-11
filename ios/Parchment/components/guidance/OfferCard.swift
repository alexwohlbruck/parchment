import ParchmentKit
import SwiftUI

/// A better way offered mid-trip (`GuidanceNotices.vue`'s offer): what it gains in the big text, how under it, Switch,
/// and a close button whose ring runs out with the offer.
struct OfferCard: View {
    let headline: String
    let detail: String?
    let countdown: OfferCountdown
    let onAccept: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: headline).font(.headline)
                if let detail {
                    Text(verbatim: detail).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button(action: onAccept) {
                Text("guidance.alternatives.switch").font(.headline).padding(.horizontal, 6).frame(minHeight: 36)
            }
            .buttonStyle(.glassProminent)
            .buttonBorderShape(.capsule)
            .tint(.green)
            CountdownCloseButton(countdown: countdown, action: onDismiss)
        }
        .padding(.leading, 16)
        .padding(.trailing, 8)
        .padding(.vertical, 8)
        .glassEffect(.regular, in: .rect(cornerRadius: 26))
    }
}

extension OfferCard {
    /// A faster, more protected or quieter route (`AlternativeOffer.vue`).
    init(_ offer: AlternativeRoutesStore.Offer, onAccept: @escaping () -> Void, onDismiss: @escaping () -> Void) {
        self.init(headline: offer.reason == .faster
                      ? t("guidance.alternatives.faster", ["duration": DurationFormat.short((offer.saved / 60).rounded() * 60)])
                      : t("guidance.alternatives.\(offer.reason.rawValue)"),
                  detail: offer.via.map { t("guidance.alternatives.via", ["street": $0]) },
                  countdown: offer.countdown, onAccept: onAccept, onDismiss: onDismiss)
    }

    /// A transit plan that arrives clearly sooner (`useBetterItinerary.ts`).
    init(_ offer: BetterItineraryStore.Offer, onAccept: @escaping () -> Void, onDismiss: @escaping () -> Void) {
        self.init(headline: t("guidance.itinerary.sooner", ["duration": DurationFormat.compact(offer.gainMs / 1000)]),
                  detail: offer.lines.isEmpty ? nil : t("guidance.itinerary.take", ["lines": TransitStageText.lineSequence(offer.lines)]),
                  countdown: offer.countdown, onAccept: onAccept, onDismiss: onDismiss)
    }
}
