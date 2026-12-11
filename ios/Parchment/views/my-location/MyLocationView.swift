import ParchmentKit
import SwiftUI

/// `MyLocation.vue`: the place panel for where the user is, headed by how precise the fix is, with free roam and
/// Directions from here.
struct MyLocationView: View {
    @Environment(WindowScope.self) private var scope
    let route: AppRoute

    @State private var resolved: Place?
    @State private var resolving = false
    @State private var requested = false

    private let location = LocationService.shared
    private let app = AppStore.shared

    var body: some View {
        let position = location.coordinates
        // Without a fix there's still a page: the waiting line and the actions, over the loading placeholder.
        PlacePanel(place: position.map { resolved ?? MyLocationText.pointPlace(at: $0) } ?? Place(id: ""), loading: resolving || position == nil,
                   failure: nil, route: route, slots: slots(position)) {}
            .task { location.start() }
            .task(id: position != nil) { await resolve(position) }
    }

    private func resolve(_ position: Coordinates?) async {
        guard let position, !requested else { return }
        requested = true
        resolving = true
        defer { resolving = false }
        resolved = try? await scope.places.details(for: .placeCoords(lat: position.lat, lng: position.lng))
    }

    private func slots(_ position: Coordinates?) -> PlacePanelSlots {
        PlacePanelSlots(title: t("myLocation.title"),
                        header: AnyView(subtitle(position)),
                        actions: AnyView(MyLocationActions(position: position)))
    }

    private func subtitle(_ position: Coordinates?) -> some View {
        Group {
            if let label = MyLocationText.label(resolved, at: position) {
                if let accuracy = MyLocationText.accuracy(location.location?.horizontalAccuracy, metric: app.unitSystem == .metric) {
                    Text(verbatim: "\(label) · \(t("myLocation.accuracy", ["distance": "\(accuracy.value) \(t("guidance.units.\(accuracy.unit)"))"]))")
                } else {
                    Text(verbatim: label)
                }
            } else {
                Text("guidance.waitingForLocation")
            }
        }
        .font(.subheadline)
        .foregroundStyle(.secondary)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Free roam in the remembered mode, with the other two a long press away, then Directions and Share.
private struct MyLocationActions: View {
    @Environment(DirectionsStore.self) private var tripStore
    @Environment(Router.self) private var router
    let position: Coordinates?

    private let guidance = GuidanceStore.shared
    private let starter = GuidanceStarter.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                freeRoam
                Button(action: directions) {
                    ActionLabel(title: "directions.directions", systemImage: "arrow.turn.up.right")
                }
                if let shareURL {
                    ShareLink(item: shareURL) { shareLabel }
                } else {
                    shareLabel.disabled(true)
                }
            }
            .buttonStyle(.plain)
            if let blocker = starter.activeBlocker { LocationBlockedNotice(blocker: blocker) }
        }
    }

    private var shareLabel: some View {
        ActionLabel(title: "general.share", systemImage: "square.and.arrow.up")
    }

    private var freeRoam: some View {
        let mode = guidance.freeMode
        return Menu {
            Section("guidance.free.otherModes") {
                ForEach(FreeMode.allCases.filter { $0 != mode }, id: \.self) { other in
                    Button { roam(other) } label: {
                        Label(t("guidance.free.start.\(other.rawValue)"), systemImage: other.symbol)
                    }
                }
            }
        } label: {
            ActionTile(prominent: true) {
                HStack(spacing: 2) {
                    Image(systemName: mode.symbol).font(.body.weight(.semibold))
                    Image(systemName: "chevron.down").font(.caption2.weight(.bold)).opacity(0.7)
                }
            } label: {
                Text(verbatim: t("guidance.free.start.\(mode.rawValue)"))
            }
        } primaryAction: {
            roam(mode)
        }
        .disabled(position == nil)
        .accessibilityHint(Text("guidance.free.otherModes"))
    }

    private func roam(_ mode: FreeMode) {
        Task { if await starter.roam(mode) { router.push(.guidance) } }
    }

    private func directions() {
        let store = tripStore
        if let here = store.currentLocationStop() { store.setStop(0, here) }
        router.push(.directions(DirectionsQuery(url: store.query)))
    }

    private var shareURL: URL? {
        guard let position else { return nil }
        let origin = ServerPreset.webOrigin(for: ServerStore.shared.selected).absoluteString
        let base = origin.hasSuffix("/") ? String(origin.dropLast()) : origin
        return URL(string: base + RouteParser.path(for: .placeCoords(lat: position.lat, lng: position.lng)))
    }
}
