import ParchmentKit
import SwiftUI

/// `StayPrices.vue`: every seller's nightly price for the plan, featured sellers first.
struct StayPrices: View {
    let offers: StayOffers?
    let loading: Bool
    let nights: Int

    @State private var freeCancellationOnly = false
    @State private var expanded = false
    @Environment(\.locale) private var locale

    private var groups: PlaceStay.OfferGroups {
        PlaceStay.groupOffers(offers?.offers ?? [], nights: nights, freeCancellationOnly: freeCancellationOnly, expanded: expanded)
    }

    var body: some View {
        let groups = groups
        Toggle("place.booking.offers.freeCancellationOnly", isOn: $freeCancellationOnly.animation(.smooth))
            .frame(minHeight: 44)
            .onChange(of: offers) { expanded = false }
        if loading {
            ForEach(0..<3, id: \.self) { _ in BookingRowSkeleton(priced: true) }
        } else if groups.featured.isEmpty && groups.others.isEmpty {
            Text("place.booking.offers.noneFree").foregroundStyle(.secondary).frame(minHeight: 44, alignment: .leading)
        } else {
            ForEach(groups.featured, id: \.seller) { row($0) }
            ForEach(Array(groups.others.enumerated()), id: \.element.seller) { index, offer in
                VStack(alignment: .leading, spacing: 2) {
                    if index == 0 && !groups.featured.isEmpty {
                        Text("place.booking.offers.allOptions").font(.footnote).foregroundStyle(.secondary).padding(.top, 4)
                    }
                    row(offer)
                }
            }
            if groups.hidden > 0 {
                Button {
                    withAnimation(.smooth) { expanded = true }
                } label: {
                    Text(verbatim: groups.hiddenFrom.map { t("place.booking.offers.morePricesFrom", ["price": money($0)]) }
                        ?? t("place.booking.offers.morePrices", ["n": groups.hidden]))
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(.rect)
                }
                .buttonStyle(.plain)
                .foregroundStyle(Theme.primary)
            }
        }
    }

    private func row(_ offer: StayOffer) -> some View {
        BookingRow(url: offer.url, logo: {
            BookingLogo(imageURL: offer.bookHere ? nil : offer.logo, systemImage: offer.bookHere ? "bed.double" : nil,
                        name: offer.seller, tinted: offer.bookHere)
        }, title: offer.bookHere ? AppInfo.nameShort : offer.seller, detail: {
            if let markers = markers(offer) { markers }
        }, trailing: {
            Text(verbatim: PlaceStay.nightlyPrice(offer, nights: nights).map(money) ?? t("place.booking.offers.seePrice"))
                .font(.body.weight(.semibold))
                .monospacedDigit()
        })
    }

    /// Short notes under a seller's name; only the in-app and free-cancellation ones are coloured.
    private func markers(_ offer: StayOffer) -> Text? {
        let parts: [Text] = [
            offer.bookHere ? Text("place.booking.offers.inApp").foregroundStyle(Theme.primary) : nil,
            offer.official ? Text("place.booking.offers.official") : nil,
            offer.freeCancellation ? Text("place.booking.offers.freeCancellation").foregroundStyle(.green) : nil,
        ].compactMap { $0 }
        guard let first = parts.first else { return nil }
        return parts.dropFirst().reduce(first) { Text("\($0) · \($1)") }
    }

    private func money(_ money: StayMoney) -> String {
        money.amount.formatted(.currency(code: money.currency).precision(.fractionLength(0)).locale(locale))
    }
}
