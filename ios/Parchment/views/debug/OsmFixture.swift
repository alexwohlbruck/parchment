#if DEBUG
import Foundation

/// Notes in central Charlotte and canned write answers, for the 26 screenshots. Nothing here reaches OpenStreetMap.
enum OsmFixture {
    static let displayName = "parchment-tester"
    static let now = "2026-12-10 15:04:00 UTC"

    static let notes: [OsmNote] = [
        OsmNote(id: 4_924_649, lat: 35.23914, lng: -80.84607, status: .open, comments: [
            OsmNoteComment(date: "2025-08-23 02:58:42 UTC", action: "opened", text: "Small bar, no name on the door"),
            OsmNoteComment(date: "2026-11-11 11:49:32 UTC", uid: 24_421_803, user: "RLiner", action: "commented",
                           text: "More info such as name would be helpful"),
        ], createdAt: "2025-08-23 02:58:42 UTC"),
        OsmNote(id: 5_669_342, lat: 35.21626, lng: -80.82356, status: .closed, comments: [
            OsmNoteComment(date: "2026-12-08 16:30:18 UTC", action: "opened", text: "Independence Park. Gazebo or nearby"),
            OsmNoteComment(date: "2026-12-08 17:28:52 UTC", uid: 83_188, user: "dannmer", action: "closed"),
        ], createdAt: "2026-12-08 16:30:18 UTC", closedAt: "2026-12-08 17:28:52 UTC"),
        OsmNote(id: 5_251_881, lat: 35.225111, lng: -80.8424255, status: .open, comments: [
            OsmNoteComment(date: "2026-04-16 00:56:36 UTC", uid: 12_370_548, user: "mapper_clt", action: "opened",
                           text: "The coffee shop here moved across the street"),
        ], createdAt: "2026-04-16 00:56:36 UTC"),
    ]

    static let duplicates = [
        DuplicateCandidate(osm: "node/11050048012", name: "Dyad Coffee", placeType: "Coffeehouse", lat: 35.2347412, lng: -80.8215861, distanceM: 4),
        DuplicateCandidate(osm: "node/13735258392", name: nil, placeType: "Cafe", lat: 35.2349, lng: -80.8219, distanceM: 38),
    ]

    static func created(lat: Double, lng: Double, text: String) -> OsmNote {
        OsmNote(id: 9_000_001, lat: lat, lng: lng, status: .open,
                comments: [OsmNoteComment(date: now, uid: 1, user: displayName, action: "opened", text: text)], createdAt: now)
    }

    static func applying(_ action: String, text: String?, status: OsmNote.Status?, to note: OsmNote) -> OsmNote {
        var next = note
        next.comments.append(OsmNoteComment(date: now, uid: 1, user: displayName, action: action, text: text))
        if let status { next.status = status }
        return next
    }

    static func submitted(_ input: SubmitEditInput) -> SubmitEditResult {
        SubmitEditResult(changesetId: 1, osmType: input.element.type, osmId: input.element.id ?? -1, version: (input.element.version ?? 0) + 1)
    }
}
#endif
