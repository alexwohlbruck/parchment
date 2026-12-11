import SwiftUI

/// `SavedTripCard.vue` as a two-line row: the name, then the day and the time range, or that it won't open here.
struct SavedTripRow: View {
    let trip: SavedTrip
    let actions: TripActions

    var body: some View {
        HStack(spacing: 12) {
            ItemIcon(look: IconLook(icon: "Route", iconPack: .lucide, color: "cobalt"), size: .md)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: TripActions.title(trip))
                    .font(.body.weight(.medium))
                    .lineLimit(1)
                Text(verbatim: subtitle)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 0)
            Menu {
                TripMenuItems(trip: trip, actions: actions)
            } label: {
                Image(systemName: "ellipsis")
                    .frame(width: 32, height: 32)
                    .contentShape(.rect)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.secondary)
            .accessibilityLabel(Text("general.more"))
        }
        .frame(minHeight: 44)
        .contentShape(.rect)
        .contextMenu { TripMenuItems(trip: trip, actions: actions) }
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            Button("general.delete", systemImage: "trash", role: .destructive) { actions.confirmDelete(trip) }
            Button(trip.isArchived ? "general.unarchive" : "general.archive",
                   systemImage: trip.isArchived ? "tray.and.arrow.up" : "archivebox") {
                actions.setArchived(trip, !trip.isArchived)
            }
            .tint(.indigo)
        }
    }

    private var subtitle: String {
        trip.body.flatMap { SavedTrips.when($0) } ?? String(localized: "library.trips.unreadable")
    }
}

extension SavedTrip {
    /// The trip page (14b's placeholder until it ships), with `st` naming this stored copy. Nil while unreadable.
    var page: AppRoute? {
        guard let body else { return nil }
        return .trip(id: body.tripId, query: DirectionsQuery(url: SavedTrips.directionsQuery(body.request),
                                                             sig: body.request["sig"]?.stringValue, st: id))
    }
}
