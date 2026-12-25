import ParchmentKit
import SwiftUI

/// A marked location's page (31n): where it is, how far and which way, its height, Directions and Delete.
struct MarkedLocationView: View {
    let id: String
    @State private var store = MarkedLocationsStore.shared
    @State private var location = LiveLocationService.shared
    @State private var contexts = WatchContextStore.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
            if let marked = store.location(id) {
                VStack(alignment: .leading) {
                    Text(Date(timeIntervalSince1970: Double(marked.createdAt) / 1000), format: .dateTime.month().day().hour().minute())
                        .foregroundStyle(.secondary)
                    Text(verbatim: MarkedLocations.coordinateText(marked.coordinates))
                        .font(.footnote)
                }
                .listRowBackground(Color.clear)
                Button {
                    WatchRouter.shared.path.append(.route(WatchDestination(name: t("watch.map.marked"), coordinates: marked.coordinates), subtitle: nil))
                } label: {
                    Text(t("directions.title"))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.glassProminent)
                .listRowBackground(Color.clear)
                .handGestureShortcut(.primaryAction)
                if let fix = location.fix {
                    Label {
                        Text(verbatim: DistanceFormat.format(meters: fix.coordinates.meters(to: marked.coordinates), units: units))
                    } icon: {
                        Image(systemName: "location.north.fill")
                            .rotationEffect(.degrees(Geodesy.bearingDeg(fix.coordinates, marked.coordinates) - (location.heading ?? 0)))
                    }
                }
                if let elevation = marked.elevation {
                    Text(t("watch.map.elevation", ["value": DistanceFormat.elevation(elevation, metric: units == .metric)]))
                }
                Button(role: .destructive) {
                    store.delete(id)
                    dismiss()
                } label: {
                    Label(t("general.delete"), systemImage: "trash")
                }
            }
        }
        .navigationTitle(t("watch.map.marked"))
        .onAppear(perform: location.start)
        .onDisappear(perform: location.stop)
    }

    private var units: UnitSystem { contexts.context?.settings.units ?? .device() }
}
