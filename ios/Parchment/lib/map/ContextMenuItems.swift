import Foundation
import ParchmentKit

/// The spot a map context menu describes (`ContextMenu.vue`'s state): the pressed point and what geocoding and
/// what3words have found so far.
nonisolated struct ContextMenuSpot: Equatable, Sendable {
    var point: Coordinates
    var name: String?
    var address: String?
    var isGeocoding = false
    var what3words: String?
}

/// One value Copy location offers, with the confirmation its copy shows.
nonisolated struct ContextMenuCopy: Equatable, Sendable {
    enum Kind: Sendable { case name, address, coordinates, plusCode, what3words }
    var kind: Kind
    var label: String
    var value: String

    var confirmation: String.LocalizationValue {
        switch kind {
        case .name: "messages.placeNameCopied"
        case .address: "messages.addressCopied"
        case .coordinates: "messages.coordinatesCopied"
        case .plusCode: "messages.plusCodeCopied"
        case .what3words: "messages.what3wordsCopied"
        }
    }
}

/// The menu's rows in web order. Rows for features the apps haven't built (Ask, vehicles) are added by those features.
nonisolated enum ContextMenuItem: Equatable, Sendable {
    case place(String)
    case loading
    case coordinates(String)
    case planRouteFrom
    case directionsHere
    case addStop
    /// A note for mappers at the spot (26).
    case addNote
    /// The map tools' submenu; its first row adds to an open measurement.
    case measure(adding: Bool)
    case copy([ContextMenuCopy])
    case viewIn([ExternalMapService])
    /// Edit map: Add a place here (26), then the outside editors.
    case edit([MapEditor])
}

nonisolated enum ContextMenuItems {
    /// Sections, split where the web puts a separator.
    static func sections(_ spot: ContextMenuSpot, multistop: Bool, measuring: Bool = false) -> [[ContextMenuItem]] {
        var first: [ContextMenuItem] = []
        if let label = placeLabel(spot) {
            first.append(.place(label))
        } else if spot.isGeocoding {
            first.append(.loading)
        }
        first.append(.coordinates(coordinatesLabel(spot.point)))
        let act: [ContextMenuItem] = (multistop ? [.addStop] : [.planRouteFrom, .directionsHere]) + [.addNote, .measure(adding: measuring)]
        let elsewhere: [ContextMenuItem] = [.copy(copies(spot)), .viewIn(ExternalMapService.allCases), .edit(MapEditor.allCases)]
        return [first, act, elsewhere]
    }

    /// The name, else the address; nil when geocoding found neither.
    static func placeLabel(_ spot: ContextMenuSpot) -> String? {
        spot.name?.nilIfEmpty ?? spot.address?.nilIfEmpty
    }

    static func coordinatesLabel(_ point: Coordinates) -> String {
        String(format: "%.5f, %.5f", point.lat, point.lng)
    }

    /// More than two stops, or at least two filled (`useMultistopDirections`).
    static func isMultistop(stops: Int, filled: Int) -> Bool {
        stops > 2 || filled >= 2
    }

    static func copies(_ spot: ContextMenuSpot) -> [ContextMenuCopy] {
        var out: [ContextMenuCopy] = []
        let name = spot.name?.nilIfEmpty, address = spot.address?.nilIfEmpty
        if let name { out.append(ContextMenuCopy(kind: .name, label: name, value: name)) }
        if let address, address != name { out.append(ContextMenuCopy(kind: .address, label: address, value: address)) }
        let p = spot.point
        out.append(ContextMenuCopy(kind: .coordinates, label: coordinatesLabel(p),
                                   value: "\(ExternalMapLinks.number(p.lat)), \(ExternalMapLinks.number(p.lng))"))
        let plus = OpenLocationCode.encode(latitude: p.lat, longitude: p.lng)
        out.append(ContextMenuCopy(kind: .plusCode, label: plus, value: plus))
        if let words = spot.what3words { out.append(ContextMenuCopy(kind: .what3words, label: words, value: words)) }
        return out
    }
}
