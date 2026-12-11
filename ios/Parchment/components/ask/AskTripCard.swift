import ParchmentKit
import SwiftUI

/// `AskTripCard.vue`: the trip the answer proposes, planned through Directions, with All ways and Open trip.
struct AskTripCard: View {
    @Environment(Router.self) private var router
    let trip: AskTrip
    let plan: AskTripPlan

    var body: some View {
        switch plan {
        case .planning:
            DirectionsLoading()
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .background(.background.secondary, in: .rect(cornerRadius: 16, style: .continuous))
        case .failed:
            Button {
                router.push(.directions())
            } label: {
                Label {
                    Text(verbatim: trip.to.name.map { t("ask.trip.directionsTo", ["name": $0]) } ?? String(localized: "ask.trip.directions"))
                } icon: {
                    Image(systemName: "arrow.turn.up.right")
                }
            }
            .buttonStyle(.bordered)
        case .planned(let response, let tripId):
            if let option = response.trips.first(where: { $0.id == tripId }) { planned(option) }
        }
    }

    private func planned(_ option: TripOption) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if let stops = trip.stops, !stops.isEmpty { via(stops).padding(.horizontal, 12).padding(.top, 12) }
            Button { TripOpener.open(option) } label: {
                TripListRow(trip: option, showsType: true)
            }
            .buttonStyle(PressedRowStyle())
            Divider()
            HStack(spacing: 8) {
                Spacer()
                Button("ask.trip.allWays") { router.push(.directions()) }
                    .buttonStyle(.bordered)
                Button("ask.trip.open") { TripOpener.open(option) }
                    .buttonStyle(.borderedProminent)
            }
            .controlSize(.small)
            .padding(10)
        }
        .background(.background.secondary, in: .rect(cornerRadius: 16, style: .continuous))
        .clipShape(.rect(cornerRadius: 16, style: .continuous))
    }

    private func via(_ stops: [AskEndpoint]) -> some View {
        let parts = stops.map { stop -> Text in
            let name = Text(verbatim: stop.name ?? String(localized: "ask.trip.stop")).foregroundStyle(.primary).fontWeight(.medium)
            let minutes = stop.minutes.map { Text(verbatim: " · " + t("ask.trip.minutes", ["count": $0])) } ?? Text(verbatim: "")
            return Text("\(Text(Image(systemName: "mappin")))\u{2009}\(name)\(minutes)")
        }
        let list = parts.enumerated().reduce(Text("ask.trip.via")) { text, item in
            Text("\(text)\(Text(verbatim: item.offset == 0 ? " " : ", "))\(item.element)")
        }
        return list.font(.footnote).foregroundStyle(.secondary)
    }
}

/// `AskRouteCard.vue`: a route Ask saved to the library, fetched when the library doesn't hold it yet.
struct AskRouteCard: View {
    @Environment(Router.self) private var router
    let saved: AskSaved

    @State private var actions = RouteActions()
    private let routes = RoutesStore.shared

    var body: some View {
        Group {
            if let route = routes.route(saved.id) {
                Button { router.push(.routeDetail(id: route.id)) } label: {
                    RouteRow(route: route, actions: actions).padding(.horizontal, 12).padding(.vertical, 8)
                }
                .buttonStyle(PressedRowStyle())
                .background(.background.secondary, in: .rect(cornerRadius: 16, style: .continuous))
                .clipShape(.rect(cornerRadius: 16, style: .continuous))
                .routeActions(actions)
            }
        }
        .task(id: saved.id) {
            if routes.route(saved.id) == nil { _ = await routes.fetch(saved.id) }
        }
    }
}

/// A canvas Ask saved to the library, with Open.
struct AskCanvasRow: View {
    @Environment(Router.self) private var router
    let saved: AskSaved

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "map")
                .foregroundStyle(.secondary)
                .frame(width: 36, height: 36)
                .background(.fill.tertiary, in: .circle)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: saved.name).font(.body.weight(.medium)).lineLimit(1)
                Text("ask.canvas.saved").font(.subheadline).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            Button("ask.canvas.open") { router.push(.canvasEditor(id: saved.id)) }
                .buttonStyle(.bordered)
                .controlSize(.small)
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 56)
        .background(.background.secondary, in: .rect(cornerRadius: 16, style: .continuous))
    }
}
