import Foundation
import ParchmentKit

/// The web's `useLibraryImport`: saved places read from Google Takeout or an Apple Maps guide link, placed by the
/// server, then saved as collections through the Library stores.
@Observable
@MainActor
final class LibraryImportModel {
    enum Step: Equatable { case pick, reading, review, saving, done }
    enum Failure: String { case empty, unreadable, badLink, failed }

    struct Progress: Equatable {
        var done = 0
        var total = 0
    }

    struct UnmappedPlace: Identifiable, Equatable {
        var id: String
        var name: String
        var lat: Double
        var lng: Double
    }

    struct Result: Equatable {
        var lists = 0
        var places = 0
        var alreadySaved = 0
        var notFound = 0
        var frequents = 0
    }

    /// Most notes one import may leave, so a big import can't flood an area.
    static let maxNotes = LibraryImportService.noteBatch
    private static let anchorSample = 5

    private(set) var step = Step.pick
    private(set) var failure: Failure?
    private(set) var progress = Progress()
    private(set) var lists: [ImportList] = []
    private(set) var labeled: [LabeledEntry] = []
    private(set) var resolved: ImportReview.Resolved = [:]
    var selectedLists: Set<String> = []
    var scheme = CollectionScheme.serverKey
    private(set) var result: Result?
    private(set) var unmapped: [UnmappedPlace] = []
    private(set) var noteOutcomes: [LibraryImportService.NoteOutcome]?
    private(set) var notingPlaces = false
    /// Category colours follow the appearance the import runs in, as the web's `themeStore.isDark`.
    var dark = false

    private let service: LibraryImportService
    private let auth: AuthStore
    private let collections: CollectionsStore
    private let bookmarks: BookmarksStore
    private let points: PrivatePointsStore
    private let mapCenter: () -> Coordinates

    init(service: LibraryImportService = LibraryImportService(), auth: AuthStore = .shared, collections: CollectionsStore = .shared,
         bookmarks: BookmarksStore = .shared, points: PrivatePointsStore = .shared,
         mapCenter: @escaping () -> Coordinates = { MapStore.shared.engine?.center ?? Coordinates(lat: 0, lng: 0) }) {
        self.service = service
        self.auth = auth
        self.collections = collections
        self.bookmarks = bookmarks
        self.points = points
        self.mapCenter = mapCenter
    }

    func counts(_ list: ImportList) -> ImportReview.Counts { ImportReview.count(list, resolved) }

    var selectedGuessed: Int {
        lists.filter { selectedLists.contains($0.key) }.reduce(0) { $0 + counts($1).guessed }
    }

    var canSave: Bool { !selectedLists.isEmpty || !labeled.isEmpty }

    static func listName(_ list: ImportList) -> String {
        if list.kind == .starred { return t("libraryImport.starred") }
        return list.name.isEmpty ? t("libraryImport.guide") : list.name
    }

    func reset() {
        step = .pick
        failure = nil
        lists = []
        labeled = []
        resolved = [:]
        result = nil
        unmapped = []
        noteOutcomes = nil
    }

    // MARK: reading

    func importGoogleTakeout(_ picked: [(name: String, data: Data)]) async {
        reset()
        step = .reading
        progress = Progress()
        do {
            let source = GoogleTakeout.read(try GoogleTakeout.files(picked))
            guard !source.isEmpty else {
                failure = .empty
                step = .pick
                return
            }
            lists = source.lists
            labeled = source.labeled
            try await resolveLists()
            showReview()
        } catch {
            failure = .unreadable
            step = .pick
        }
    }

    func importAppleGuide(_ url: String) async {
        reset()
        step = .reading
        progress = Progress()
        do {
            let guide = try await service.appleGuide(url.trimmingCharacters(in: .whitespacesAndNewlines))
            lists = [ImportList(key: "apple:\(url)", name: guide.name ?? "", kind: .guide,
                                entries: guide.places.map { ImportEntry(key: $0.key, name: $0.place?.name ?? "") })]
            resolved = Dictionary(guide.places.map { ($0.key, $0) }, uniquingKeysWith: { _, last in last })
            showReview()
        } catch {
            failure = (error as? ApiError)?.statusCode == 400 ? .badLink : .failed
            step = .pick
        }
    }

    private func showReview() {
        selectedLists = Set(lists.map(\.key))
        step = .review
    }

    /// Tries a few of the list's names around each anchor and keeps the one that finds the most.
    private func pickAnchor(_ batch: [ImportEntry], everything: [ImportEntry]) async throws -> (near: Coordinates, answers: [ResolvedCandidate]) {
        let sample = Array(batch.prefix(Self.anchorSample))
        var best: (near: Coordinates, answers: [ResolvedCandidate], found: Int)?
        for near in ImportReview.searchAnchors(everything, resolved, fallback: mapCenter()) {
            let answers = try await service.resolve(sample, near: near)
            let found = answers.filter { $0.status != .missing }.count
            if best == nil || found > best!.found { best = (near, answers, found) }
            if found == sample.count { break }
        }
        let rest = Array(batch.dropFirst(Self.anchorSample))
        let near = best?.near ?? mapCenter()
        return (near, (best?.answers ?? []) + (rest.isEmpty ? [] : try await service.resolve(rest, near: near)))
    }

    private func resolveLists() async throws {
        progress = Progress(total: lists.reduce(0) { $0 + $1.entries.count })
        let everything = lists.flatMap(\.entries)
        for list in ImportReview.listOrder(lists) {
            let entries = ImportReview.resolveOrder(list)
            var anchor: Coordinates?
            for start in stride(from: 0, to: entries.count, by: LibraryImportService.resolveBatch) {
                let batch = Array(entries[start..<min(start + LibraryImportService.resolveBatch, entries.count)])
                let near = ImportReview.placedCenter(list.entries, resolved) ?? anchor
                let answers: [ResolvedCandidate]
                if near != nil || batch.contains(where: { $0.lat != nil }) {
                    answers = try await service.resolve(batch, near: near ?? mapCenter())
                } else {
                    let picked = try await pickAnchor(batch, everything: everything)
                    anchor = picked.near
                    answers = picked.answers
                }
                for answer in answers { resolved[answer.key] = answer }
                progress.done += batch.count
            }
        }
    }

    // MARK: saving

    private func bookmarkFields(_ place: ImportedPlace) -> [String: JSONValue] {
        let color = place.category.map { CategoryPaletteStore.shared.color($0, dark: dark) }
        var fields: [String: JSONValue] = [
            "externalIds": .object(place.externalIds.mapValues(JSONValue.string)), "name": .string(place.name),
            "lat": .number(place.lat), "lng": .number(place.lng), "iconColor": .string(ThemeColorMatch.closest(color).rawValue),
        ]
        if let address = place.address { fields["address"] = .string(address) }
        if let icon = place.icon { fields["icon"] = .string(icon) }
        if let iconPack = place.iconPack { fields["iconPack"] = .string(iconPack) }
        return fields
    }

    /// The user's own collection with this name, so importing the same export twice adds to it.
    private func ownCollection(named name: String) -> Collection? {
        let wanted = name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return collections.collections.first {
            $0.userId == auth.me?.id && $0.name?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == wanted
        }
    }

    private func targetCollection(_ list: ImportList) async throws -> Collection {
        let name = Self.listName(list)
        if let existing = ownCollection(named: name) { return existing }
        return try await collections.create(CollectionMetadata(name: name), scheme: scheme)
    }

    /// Adds the place to a collection, reusing the user's bookmark for it when they already saved it elsewhere.
    private func fileBookmark(_ fields: [String: JSONValue], externalIds: [String: String], in collectionId: String) async throws {
        if let saved = bookmarks.bookmarks.first(where: { $0.frequentType == nil && ExternalIds.isSamePlace(externalIds, $0.externalIds) }) {
            _ = try await bookmarks.setCollections(saved, saved.collectionIds + [collectionId])
            return
        }
        var fields = fields
        fields["collectionIds"] = [.string(collectionId)]
        _ = try await bookmarks.create(fields)
    }

    private func saveToPrivate(_ fields: [String: JSONValue], externalIds: [String: String], in collection: Collection) async throws -> Bool {
        await points.load(collection)
        if (points.points[collection.id] ?? []).contains(where: { ExternalIds.isSamePlace(externalIds, $0.point.externalIds.compactMapValues(\.stringValue)) }) {
            return false
        }
        _ = try await points.add(CollectionPoint(json: .object(fields)), to: collection)
        return true
    }

    private func saveList(_ list: ImportList) async throws -> (saved: Int, alreadySaved: Int) {
        let places = list.entries.compactMap { resolved[$0.key]?.place }
        guard !places.isEmpty else { return (0, 0) }
        let collection = try await targetCollection(list)
        var existing = collection.isPrivate ? [] : bookmarks.inCollection(collection.id).map(\.externalIds)
        var saved = 0
        for place in places {
            let fields = bookmarkFields(place)
            if collection.isPrivate {
                if try await saveToPrivate(fields, externalIds: place.externalIds, in: collection) { saved += 1 }
                continue
            }
            if existing.contains(where: { ExternalIds.isSamePlace(place.externalIds, $0) }) { continue }
            try await fileBookmark(fields, externalIds: place.externalIds, in: collection.id)
            existing.append(place.externalIds)
            saved += 1
        }
        return (saved, places.count - saved)
    }

    /// Home and Work only when none is set yet; other labels unless one by that name exists.
    private func saveFrequents() async throws -> Int {
        var saved = 0
        for labeled in labeled {
            let entry = labeled.entry
            guard let lat = entry.lat, let lng = entry.lng else { continue }
            let taken = bookmarks.bookmarks.contains { bookmark in
                labeled.label == .custom
                    ? bookmark.frequentType == .custom && bookmark.name.lowercased() == entry.name.lowercased()
                    : bookmark.frequentType?.rawValue == labeled.label.rawValue
            }
            if taken { continue }
            var fields: [String: JSONValue] = [
                "externalIds": ["coords": .string(String(format: "%.6f/%.6f", lat, lng))], "name": .string(entry.name),
                "lat": .number(lat), "lng": .number(lng), "frequentType": .string(labeled.label.rawValue), "collectionIds": [],
            ]
            if let address = entry.address { fields["address"] = .string(address) }
            _ = try await bookmarks.create(fields)
            saved += 1
        }
        return saved
    }

    func save() async {
        step = .saving
        let chosen = lists.filter { selectedLists.contains($0.key) }
        progress = Progress(total: chosen.count)
        var totals = Result()
        do {
            for list in chosen {
                let (saved, alreadySaved) = try await saveList(list)
                if saved > 0 { totals.lists += 1 }
                totals.places += saved
                totals.alreadySaved += alreadySaved
                totals.notFound += counts(list).missing
                progress.done += 1
            }
            totals.frequents = try await saveFrequents()
        } catch {
            failure = .failed
        }
        async let refreshedBookmarks: Void = bookmarks.refresh()
        async let refreshedCollections: Void = collections.refresh()
        _ = await (refreshedBookmarks, refreshedCollections)
        result = totals
        unmapped = chosen.flatMap { list in
            list.entries.compactMap { entry in
                guard let answer = resolved[entry.key], answer.status == .located, let place = answer.place, !entry.pin else { return nil }
                return UnmappedPlace(id: entry.key, name: place.name, lat: place.lat, lng: place.lng)
            }
        }
        step = .done
    }

    #if DEBUG
    func applyFixture(step: Step, progress: Progress = Progress(), lists: [ImportList] = [], labeled: [LabeledEntry] = [],
                      resolved: [ResolvedCandidate] = [], result: Result? = nil, unmapped: [UnmappedPlace] = []) {
        self.step = step
        self.progress = progress
        self.lists = lists
        self.labeled = labeled
        self.resolved = Dictionary(uniqueKeysWithValues: resolved.map { ($0.key, $0) })
        self.result = result
        self.unmapped = unmapped
        selectedLists = Set(lists.map(\.key))
    }
    #endif

    func leaveNotes(_ places: [UnmappedPlace]) async {
        notingPlaces = true
        defer { notingPlaces = false }
        do {
            noteOutcomes = try await service.leaveNotes(places.prefix(Self.maxNotes).map { ($0.name, $0.lat, $0.lng) })
        } catch {
            noteOutcomes = places.map { _ in .failed }
        }
    }
}
