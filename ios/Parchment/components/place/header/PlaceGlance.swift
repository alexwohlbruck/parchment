import CoreLocation
import ParchmentKit
import SwiftUI

/// Maps' at-a-glance strip: Hours, Rating and Distance as captioned columns divided by hairlines.
struct PlaceGlance: View {
    let place: Place

    @Environment(\.locale) private var locale

    @Environment(MapStore.self) private var map

    private struct Column: Identifiable {
        let id: String
        let caption: Text
        let value: Text
    }

    var body: some View {
        let columns = columns
        // Hours alone would only repeat the status line above.
        if columns.contains(where: { $0.id != "hours" }) {
            HStack(alignment: .top, spacing: 0) {
                ForEach(Array(columns.enumerated()), id: \.element.id) { index, column in
                    if index > 0 { Divider().frame(height: 36).padding(.horizontal, 12) }
                    VStack(alignment: .leading, spacing: 2) {
                        column.caption.font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        column.value.font(.subheadline.weight(.semibold)).lineLimit(1)
                    }
                    .accessibilityElement(children: .combine)
                }
                Spacer(minLength: 0)
            }
        }
    }

    private var columns: [Column] {
        var columns: [Column] = []
        if let status = PlaceHours.resolve(place.openingHours?.value, timezone: place.timezone) {
            let text = PlaceHours.describe(status, locale: locale).text
            let color: Color = status.state == .permanentlyClosed ? .secondary : status.isOpen ? .green : .red
            columns.append(Column(id: "hours", caption: Text("search.hours.label"), value: Text(text).foregroundStyle(color)))
        }
        if let rating = place.ratings?.rating.value {
            let count = Int(place.ratings?.reviewCount?.value ?? 0)
            let caption = count > 0 ? Text(verbatim: t("place.reviews.ratings", count: count)) : Text("place.reviews.title")
            let value = Text(Image(systemName: "star.fill")).foregroundStyle(.orange)
                + Text(verbatim: " " + (rating * 5).formatted(.number.precision(.fractionLength(1)).locale(locale)))
            columns.append(Column(id: "rating", caption: caption, value: value))
        }
        if let user = map.engine?.userLocation, let center = place.geometry?.value.center {
            let meters = CLLocation(latitude: user.lat, longitude: user.lng)
                .distance(from: CLLocation(latitude: center.lat, longitude: center.lng))
            columns.append(Column(id: "distance", caption: Text("measure.distance"),
                                  value: Text(DistanceFormat.format(meters: meters, units: AppStore.shared.unitSystem, locale: locale))))
        }
        return columns
    }
}
