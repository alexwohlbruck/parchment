import Foundation
import ParchmentKit

/// Where a place is saved, and the writes that change it (`usePlaceCollections`, `bookmarks.service.ts`,
/// `CollectionPicker.vue`'s toggle): each change is optimistic and confirmed with Undo.
@MainActor
struct SavedPlaceActions {
    var collections: CollectionsStore = .shared
    var bookmarks: BookmarksStore = .shared
    var points: PrivatePointsStore = .shared
    var banners: BannerStore = .shared
    var router: Router = .shared

    /// A place as saving needs it: its ids, and the fields a new bookmark or point records.
    struct Target {
        var externalIds: [String: String]
        var fields: Result<[String: JSONValue], BookmarkFields.ProblemError>
        /// What `/places/details` reported, before the bookmark list has it.
        var reportedCollectionIds: [String] = []

        init(place: Place) {
            externalIds = place.externalIds
            let category = place.icon?.category
            fields = BookmarkFields.of(place, categoryColor: category.map { CategoryPaletteStore.shared.color($0, dark: false) })
            reportedCollectionIds = place.collectionIds ?? []
        }

        init(bookmark: Bookmark) {
            externalIds = bookmark.externalIds
            var fields = bookmark.row
            for key in ["id", "userId", "createdAt", "updatedAt", "collectionIds", "frequentType"] { fields[key] = nil }
            self.fields = .success(fields)
        }
    }

    // MARK: reading

    func bookmark(for target: Target) -> Bookmark? { bookmarks.matching(target.externalIds) }

    /// Collection id → the place's point in it.
    func privatePoints(for target: Target) -> [String: DecryptedPoint] {
        var found: [String: DecryptedPoint] = [:]
        for (collectionId, list) in points.points {
            if let point = list.first(where: { ExternalIds.isSamePlace(target.externalIds, $0.point.externalIds.compactMapValues(\.stringValue)) }) {
                found[collectionId] = point
            }
        }
        return found
    }

    /// Every collection the place is in: shareable from its bookmark, private from decrypted points.
    func collectionIds(for target: Target) -> [String] {
        let shareable = bookmark(for: target)?.collectionIds ?? (bookmarks.hasLoaded ? [] : target.reportedCollectionIds)
        var ids = shareable
        for id in privatePoints(for: target).keys where !ids.contains(id) { ids.append(id) }
        return ids
    }

    func isSaved(_ target: Target) -> Bool {
        !collectionIds(for: target).isEmpty || bookmark(for: target)?.frequentType != nil
    }

    /// Decrypts the places of every private collection that opens here, so the picker and Saved in can match them.
    func loadPrivatePoints() async {
        for collection in collections.collections where collection.isPrivate && !collection.locked {
            await points.load(collection)
        }
    }

    // MARK: writing

    func toggle(_ collection: Collection, for target: Target) async {
        if collection.isPrivate {
            await togglePrivate(collection, for: target)
        } else if let bookmark = bookmark(for: target) {
            await toggleShareable(collection, bookmark: bookmark)
        } else {
            await saveNew(into: collection, for: target)
        }
    }

    private func togglePrivate(_ collection: Collection, for target: Target) async {
        let name = CollectionDisplay.title(collection)
        if let point = privatePoints(for: target)[collection.id] {
            do {
                try await points.remove(point)
                var current = point
                banners.undoable(t("history.removedFrom", ["name": point.point.name, "collection": name]),
                                 undone: t("history.putBackIn", ["name": point.point.name, "collection": name])) {
                    current = try await points.add(point.point, to: collection)
                } redo: {
                    try await points.remove(current)
                }
            } catch {
                banners.error(String(localized: "services.bookmarks.removeFromCollectionError"))
            }
            return
        }
        guard let fields = checked(target.fields) else { return }
        do {
            var point = try await points.add(CollectionPoint(json: .object(fields)), to: collection)
            collections.setLastSaved(collection.id)
            banners.undoable(t("history.savedTo", ["name": point.point.name, "collection": name]),
                             undone: t("history.removed", ["name": point.point.name]), extra: [view(collection)]) {
                try await points.remove(point)
            } redo: {
                point = try await points.add(point.point, to: collection)
            }
        } catch {
            banners.error(String(localized: "services.bookmarks.saveError"))
        }
    }

    private func toggleShareable(_ collection: Collection, bookmark: Bookmark) async {
        let before = SavedState(bookmark: bookmark, collectionIds: bookmark.collectionIds)
        let adding = !bookmark.collectionIds.contains(collection.id)
        let ids = adding ? [collection.id] + bookmark.collectionIds : bookmark.collectionIds.filter { $0 != collection.id }
        do {
            let after = try await bookmarks.setCollections(bookmark, ids)
            if adding { collections.setLastSaved(collection.id) }
            confirm(from: before, to: after.map { SavedState(bookmark: $0, collectionIds: ids) }, id: bookmark.id,
                    view: adding ? collection : nil)
        } catch {
            banners.error(String(localized: (error as? ApiError)?.statusCode == 404 ? "services.bookmarks.updateErrorNotFound" : "services.bookmarks.updateError"))
        }
    }

    private func saveNew(into collection: Collection, for target: Target) async {
        guard var fields = checked(target.fields) else { return }
        fields["collectionIds"] = .array([.string(collection.id)])
        do {
            let created = try await bookmarks.create(fields)
            collections.setLastSaved(collection.id)
            confirm(from: nil, to: SavedState(bookmark: created, collectionIds: [collection.id]), id: created.id, view: collection)
        } catch {
            banners.error(String(localized: "services.bookmarks.saveError"))
        }
    }

    /// `setFrequent`: the place's bookmark takes the type, or a standalone one is made for it.
    func setFrequent(_ type: FrequentType, for target: Target, name: String? = nil) async {
        let label = name?.nilIfEmpty ?? String(localized: String.LocalizationValue(Frequents.meta(type).labelKey))
        let existing = bookmark(for: target)
        let before = existing.map { SavedState(bookmark: $0, collectionIds: $0.collectionIds) }
        do {
            let result: Bookmark?
            if let existing {
                var fields: [String: JSONValue] = ["frequentType": .string(type.rawValue)]
                if let name = name?.nilIfEmpty { fields["name"] = .string(name) }
                result = try await bookmarks.update(existing.id, fields)
            } else {
                guard var fields = checked(target.fields) else { return }
                fields["collectionIds"] = .array([])
                fields["frequentType"] = .string(type.rawValue)
                if let name = name?.nilIfEmpty { fields["name"] = .string(name) }
                result = try await bookmarks.create(fields)
            }
            guard let result else { return }
            restorable(t("services.bookmarks.frequentSet", ["label": label]),
                       undone: describe(from: SavedState(bookmark: result, collectionIds: result.collectionIds), to: before, undoing: true),
                       before: before, after: SavedState(bookmark: result, collectionIds: result.collectionIds), id: result.id)
        } catch {
            banners.error(String(localized: "services.bookmarks.saveError"))
        }
    }

    func clearFrequent(_ bookmark: Bookmark) async {
        guard let type = bookmark.frequentType else { return }
        let label = String(localized: String.LocalizationValue(Frequents.meta(type).labelKey))
        let before = SavedState(bookmark: bookmark, collectionIds: bookmark.collectionIds)
        do {
            let result = try await bookmarks.update(bookmark.id, ["frequentType": .null])
            let after = result.map { SavedState(bookmark: $0, collectionIds: $0.collectionIds) }
            restorable(t("services.bookmarks.frequentRemoved", ["label": label]),
                       undone: describe(from: after, to: before, undoing: true), before: before, after: after, id: result?.id ?? bookmark.id)
        } catch {
            banners.error(String(localized: "services.bookmarks.updateError"))
        }
    }

    /// `BookmarkForm`: the name and frequent type.
    func edit(_ bookmark: Bookmark, name: String, frequentType: FrequentType?) async -> Bool {
        let before = SavedState(bookmark: bookmark, collectionIds: bookmark.collectionIds)
        do {
            let result = try await bookmarks.update(bookmark.id, ["name": .string(name), "frequentType": frequentType.map { .string($0.rawValue) } ?? .null])
            confirm(from: before, to: result.map { SavedState(bookmark: $0, collectionIds: $0.collectionIds) }, id: bookmark.id, view: nil)
            return true
        } catch {
            banners.error(String(localized: (error as? ApiError)?.statusCode == 404 ? "services.bookmarks.updateErrorNotFound" : "services.bookmarks.updateError"))
            return false
        }
    }

    // MARK: confirming

    private func confirm(from before: SavedState?, to after: SavedState?, id: String, view collection: Collection?) {
        restorable(describe(from: before, to: after, undoing: false), undone: describe(from: after, to: before, undoing: true),
                   extra: collection.map { [view($0)] } ?? [], before: before, after: after, id: id)
    }

    /// Undo puts the bookmark back as it was, and Redo as it became; either may make it again under a new id.
    private func restorable(_ text: String, undone: String, extra: [BannerStore.Action] = [], before: SavedState?, after: SavedState?, id: String) {
        var current = id
        let restore = { [bookmarks] (state: SavedState?) in
            let restored = try await bookmarks.restore(state, currentId: bookmarks.bookmark(current)?.id)
            if let restored { current = restored.id }
        }
        banners.undoable(text, undone: undone, extra: extra) { try await restore(before) } redo: { try await restore(after) }
    }

    private func describe(from: SavedState?, to: SavedState?, undoing: Bool) -> String {
        BookmarkHistory.describe(from: from, to: to, undoing: undoing,
                                 unnamed: String(localized: "library.entities.bookmarks.title.singular"),
                                 collectionNames: { ids in ids.compactMap { collections.collection($0) }.map(CollectionDisplay.title).joined(separator: ", ") },
                                 t: { t($0, $1) })
    }

    private func view(_ collection: Collection) -> BannerStore.Action {
        BannerStore.Action(title: String(localized: "general.view")) { [router] in router.push(.collection(id: collection.id)) }
    }

    private func checked(_ fields: Result<[String: JSONValue], BookmarkFields.ProblemError>) -> [String: JSONValue]? {
        switch fields {
        case .success(let fields): return fields
        case .failure(let error):
            banners.error(String(localized: error.problem == .noExternalIds ? "services.bookmarks.saveErrorNoOsmId" : "services.bookmarks.saveErrorNoCoordinates"))
            return nil
        }
    }
}
