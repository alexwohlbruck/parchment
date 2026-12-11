import ParchmentKit
import SwiftUI

/// Maps' action row: equal-width glass buttons, each a symbol over a short label. Directions leads, then Call and
/// Website when the place has them, Save, Share and More, as `PlaceActions.vue` offers them.
struct PlaceActions: View {
    @Environment(DirectionsStore.self) private var directions
    @Environment(MapStore.self) private var map
    let place: Place
    let route: AppRoute

    @Environment(\.openURL) private var openURL
    @Environment(\.openInApp) private var openInApp
    @State private var isSharing = false

    @Environment(Router.self) private var router

    private var phoneURL: URL? {
        place.contactInfo?.phone?.value.nilIfEmpty.flatMap { URL(string: "tel:\($0.filter { !$0.isWhitespace })") }
    }

    private var website: URL? { PlaceDetails.websites(place).lazy.compactMap(SafeHref.url).first }

    /// Every button at one label size: when the row can't hold them, or would pass five, Website and then Call move into
    /// More.
    var body: some View {
        ViewThatFits(in: .horizontal) {
            row(call: phoneURL, website: fitsFive ? website : nil)
            row(call: phoneURL, website: nil)
            row(call: nil, website: nil)
        }
        .contextualCommands(place.name?.value, paletteCommands, id: [place.id, destination.map { "\($0.lat),\($0.lng)" }])
        .sheet(isPresented: $isSharing) {
            ActivityView(url: shareURL, title: place.name?.value).presentationDetents([.medium, .large])
        }
    }

    /// The place's actions in the palette, as `PlacePanel.vue` offers them.
    private func paletteCommands() -> [PaletteCommand] {
        func command(_ key: String, _ systemImage: String, description: String? = nil, shortcut: Hotkey? = nil,
                     action: @escaping () -> Void) -> PaletteCommand {
            PaletteCommand(id: "place.\(key)", name: t("palette.commands.place.\(key).name"),
                           description: description ?? Localized.string("palette.commands.place.\(key).description"),
                           keywords: Localized.string("palette.commands.place.\(key).keywords"),
                           systemImage: systemImage, shortcut: shortcut, run: { _ in action() })
        }
        let phone = place.contactInfo?.phone?.value.nilIfEmpty
        return (destination == nil ? [] : [
            command("directions", "arrow.turn.up.right", shortcut: .directions, action: directionsTo),
            command("directionsFrom", "point.topleft.down.to.point.bottomright.curvepath", action: directionsFrom),
        ])
            + (phoneURL.map { url in [command("call", "phone", description: phone) { openURL(url) }] } ?? [])
            + (website.map { url in [command("website", "safari", description: url.host()) { openInApp(url) }] } ?? [])
            + [command("share", "square.and.arrow.up") { isSharing = true }]
            + (editRoute.map { route in [command("edit", "pencil") { router.push(route) }] } ?? [])
    }

    private func row(call: URL?, website: URL?) -> some View {
        HStack(spacing: 8) {
            Button(action: directionsTo) {
                PlaceDirectionsLabel(destination: destination)
            }
            .disabled(destination == nil)

            if let call {
                Button { openURL(call) } label: {
                    ActionLabel(title: "palette.commands.place.call.name", systemImage: "phone.fill")
                }
            }

            if let website {
                Button { openInApp(website) } label: {
                    ActionLabel(title: "place.details.website", systemImage: "safari.fill")
                }
            }

            if showsSave {
                SaveButton(place: place)
            }

            ShareLink(item: shareURL, subject: Text(verbatim: place.name?.value ?? ""),
                      preview: SharePreview(place.name?.value ?? shareURL.absoluteString)) {
                ActionLabel(title: "general.share", systemImage: "square.and.arrow.up")
            }

            Menu {
                OpenInNewWindowButton(route: route)
                if call == nil, let phoneURL {
                    Button { openURL(phoneURL) } label: { Label("palette.commands.place.call.name", systemImage: "phone") }
                }
                if website == nil, let site = self.website {
                    Button { openInApp(site) } label: { Label("place.details.website", systemImage: "safari") }
                }
                Button(action: directionsFrom) {
                    Label("directions.planRoute", systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                }
                .disabled(destination == nil)
                if AskStore.shared.isOffered, !place.id.isEmpty {
                    Button {
                        router.push(.ask(AskQuery(placeId: place.id, placeName: place.name?.value)))
                    } label: {
                        Label("ask.aboutPlace.action", systemImage: "questionmark.bubble")
                    }
                }
                if let edit = editRoute {
                    Button { router.push(edit) } label: { Label("quickEdit.editPlace", systemImage: "pencil") }
                }
            } label: {
                ActionLabel(title: "general.more", systemImage: "ellipsis")
            }
        }
        .buttonStyle(.plain)
    }

    /// The pin the user opened, which can sit metres from the record's canonical centre.
    private var destination: Coordinates? {
        let pin = map.selectedPlace
        return pin?.owner == route ? pin?.center : place.geometry?.value.center
    }

    private func directionsTo() {
        guard let destination else { return }
        let store = directions
        store.directionsTo(place, at: destination)
        router.push(.directions(DirectionsQuery(url: store.query)))
    }

    private func directionsFrom() {
        guard let destination else { return }
        let store = directions
        store.directionsFrom(place, at: destination)
        router.push(.directions(DirectionsQuery(url: store.query)))
    }

    /// Directions, Share and More always show; Save, Call and Website share the other two places.
    private var fitsFive: Bool {
        [showsSave, phoneURL != nil, website != nil].filter { $0 }.count <= 2
    }

    private var showsSave: Bool { !place.externalIds.isEmpty && canSave }

    private var canSave: Bool {
        let auth = AuthStore.shared
        return auth.permissions.isEmpty || auth.hasPermission(.only(.libraryWrite))
    }

    private var shareURL: URL {
        let origin = ServerPreset.webOrigin(for: ServerStore.shared.selected).absoluteString
        let base = origin.hasSuffix("/") ? String(origin.dropLast()) : origin
        return URL(string: base + RouteParser.path(for: route)) ?? URL(string: origin)!
    }

    /// Only an OSM element can be edited.
    private var editRoute: AppRoute? {
        guard let osm = place.externalIds["osm"] else { return nil }
        let parts = osm.split(separator: "/")
        guard parts.count == 2, let type = OsmElementType(rawValue: String(parts[0])),
              parts[1].allSatisfy(\.isNumber), let id = Int(parts[1])
        else { return nil }
        return .quickEditElement(type: type, id: id)
    }
}

/// Directions, or with premium and a fix, the stored mode's icon over the time from the user to the place
/// (`usePlaceTravelTime`).
private struct PlaceDirectionsLabel: View {
    let destination: Coordinates?

    @Environment(DirectionsStore.self) private var store
    private let location = LocationService.shared

    var body: some View {
        let travel = travelTime
        let seconds: Double? = if case .ready(let seconds)? = travel?.time { seconds } else { nil }
        ActionTile(prominent: true) {
            if let seconds, let travel {
                LucideGlyph(name: travel.mode == SelectedMode.multi ? "CornerUpRight" : TravelModeIcons.modeIcons[travel.mode] ?? "CornerUpRight",
                            size: 18)
                    .transition(.opacity)
            } else {
                Image(systemName: "arrow.turn.up.right").font(.body.weight(.semibold)).transition(.opacity)
            }
        } label: {
            if let seconds {
                Text(verbatim: DurationFormat.long(seconds)).contentTransition(.numericText(value: seconds))
            } else {
                Text("directions.directions")
            }
        }
        .accessibilityElement(children: .combine)
        .animation(.smooth, value: travel?.time)
        .task(id: requestKey) {
            guard let from = location.coordinates, let destination, isPremium else { return }
            try? await Task.sleep(for: .milliseconds(400))
            guard !Task.isCancelled else { return }
            await store.estimatePlace(from: from, to: destination)
        }
    }

    private var isPremium: Bool { AuthStore.shared.hasPermission(.only(.premiumNavigation)) }

    private var travelTime: (mode: String, time: TravelTime)? {
        guard isPremium, let from = location.coordinates, let destination else { return nil }
        return store.placeTravelTime(from: from, to: destination)
    }

    /// Changes only when the place or the fix moves by about 10 m, so walking around doesn't re-ask.
    private var requestKey: String {
        guard let from = location.coordinates, let destination else { return "" }
        return ModeEstimates.key(points: [from, destination], departureTime: nil, preferences: store.selectedMode)
    }
}
