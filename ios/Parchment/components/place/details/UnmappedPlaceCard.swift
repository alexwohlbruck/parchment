import ParchmentKit
import SwiftUI

/// `UnmappedPlaceCard.vue`: a place Ask found on the web that OpenStreetMap doesn't have yet, with the ways to put it
/// there: add it (or update what it replaced) and tell mappers.
struct UnmappedPlaceCard: View {
    @Environment(Router.self) private var router
    let place: Place

    var body: some View {
        if let unmapped = place.unmapped, place.externalIds["osm"] == nil, place.geometry != nil {
            let site = place.sources.first?.name ?? ""
            let former = unmapped["replaces"]?["formerName"]?.stringValue
            VStack(alignment: .leading, spacing: 4) {
                Text(unmapped["opensSoon"]?.boolValue == true ? "place.unmapped.opensSoonTitle" : "place.unmapped.title")
                    .font(.headline)
                Text(verbatim: former.map { t("place.unmapped.replacesDescription", ["site": site, "former": $0]) }
                    ?? t("place.unmapped.description", ["site": site]))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                if let center = place.geometry?.value.center {
                    HStack(spacing: 8) {
                        Button { router.push(addRoute(unmapped, at: center)) } label: {
                            Label(unmapped["replaces"] == nil ? "place.unmapped.add" : "place.unmapped.update", systemImage: "mappin.and.ellipse")
                        }
                        .buttonStyle(.borderedProminent)
                        Button {
                            router.push(.noteCreate(NoteCreateQuery(lat: center.lat, lng: center.lng,
                                                                           text: unmapped["noteText"]?.stringValue ?? "", place: place.id)))
                        } label: {
                            Label("place.unmapped.note", systemImage: "text.bubble")
                        }
                        .buttonStyle(.bordered)
                    }
                    .controlSize(.small)
                    .padding(.top, 8)
                }
                if OsmAccountService.shared.isConnected {
                    Text("place.unmapped.autoNote").font(.caption).foregroundStyle(.secondary).padding(.top, 4)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 12, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(Color(.separator), style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
            }
        }
    }

    private func addRoute(_ unmapped: JSONValue, at center: Coordinates) -> AppRoute {
        if let replaces = unmapped["replaces"], let type = replaces["type"]?.stringValue.flatMap(OsmElementType.init(rawValue:)),
           let id = replaces["id"]?.numberValue {
            return .quickEditElement(type: type, id: Int(id), place: place.id)
        }
        return .quickEditNew(QuickEditQuery(lat: center.lat, lng: center.lng, place: place.id))
    }
}
