import SwiftUI

/// Maps' action row: equal-width glass buttons, each a symbol over a short label. Directions leads, then Call and
/// Website when the place has them, Save, Share and More, as `PlaceActions.vue` offers them.
struct PlaceActions: View {
    let place: Place
    let route: AppRoute

    @Environment(\.openURL) private var openURL
    @Environment(\.openInApp) private var openInApp

    private let router = Router.shared

    var body: some View {
        HStack(spacing: 8) {
            Button {
                router.push(.directions)
            } label: {
                ActionLabel(title: "directions.directions", systemImage: "arrow.turn.up.right")
            }
            .buttonStyle(.glassProminent)
            .disabled(place.geometry == nil)

            if let phone = place.contactInfo?.phone?.value.nilIfEmpty,
               let url = URL(string: "tel:\(phone.filter { !$0.isWhitespace })") {
                Button { openURL(url) } label: {
                    ActionLabel(title: "palette.commands.place.call.name", systemImage: "phone.fill")
                }
            }

            if let website = PlaceDetails.websites(place).lazy.compactMap(SafeHref.url).first {
                Button { openInApp(website) } label: {
                    ActionLabel(title: "place.details.website", systemImage: "safari.fill")
                }
            }

            if !place.externalIds.isEmpty, canSave {
                SaveButton(place: place)
            }

            ShareLink(item: shareURL, subject: Text(verbatim: place.name?.value ?? ""),
                      preview: SharePreview(place.name?.value ?? shareURL.absoluteString)) {
                ActionLabel(title: "general.share", systemImage: "square.and.arrow.up")
            }

            Menu {
                Button {
                    router.push(.directions)
                } label: {
                    Label("directions.planRoute", systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                }
                .disabled(place.geometry == nil)
                if let edit = editRoute {
                    Button { router.push(edit) } label: { Label("quickEdit.editPlace", systemImage: "pencil") }
                }
            } label: {
                ActionLabel(title: "general.more", systemImage: "ellipsis")
            }
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.roundedRectangle(radius: 16))
        .controlSize(.small)
    }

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

/// A symbol over its label, filling an equal share of the row.
private struct ActionLabel: View {
    let title: LocalizedStringKey
    let systemImage: String

    var body: some View {
        VStack(spacing: 4) {
            Image(systemName: systemImage).font(.body.weight(.semibold)).frame(height: 22)
            Text(title).font(.caption.weight(.medium)).lineLimit(1).minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, minHeight: 50)
    }
}
