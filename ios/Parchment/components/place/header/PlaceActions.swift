import SwiftUI

/// Directions, Share and More, as `PlaceActions.vue`. Save waits for Library.
struct PlaceActions: View {
    let place: Place
    let route: AppRoute

    private let router = Router.shared

    var body: some View {
        HStack(spacing: 8) {
            Button {
                router.push(.directions)
            } label: {
                Label("directions.directions", systemImage: "arrow.turn.up.right")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .disabled(place.geometry == nil)

            ShareLink(item: shareURL, subject: Text(verbatim: place.name?.value ?? ""),
                      preview: SharePreview(place.name?.value ?? shareURL.absoluteString)) {
                Image(systemName: "square.and.arrow.up")
                    .accessibilityLabel("general.share")
                    .frame(width: 22, height: 22)
            }
            .buttonStyle(.bordered)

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
                Image(systemName: "ellipsis")
                    .accessibilityLabel("general.more")
                    .frame(width: 22, height: 22)
            }
            .buttonStyle(.bordered)
        }
        .controlSize(.large)
        .buttonBorderShape(.capsule)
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
