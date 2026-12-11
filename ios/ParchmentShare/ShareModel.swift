import Foundation
import Observation
import ParchmentKit
import UniformTypeIdentifiers

/// Reads what was shared, resolves it to a place through the server, and queues the save for the app to commit.
@MainActor @Observable
final class ShareModel {
    enum State: Equatable {
        case loading, signedOut, notAPlace, saved
        case place(name: String, coordinates: Coordinates)
    }

    private(set) var state = State.loading
    private(set) var collections: [PlatformSnapshot.Collection] = []
    var collectionId: String?

    private let items: [NSExtensionItem]
    private let finish: () -> Void
    static let savedPause: Duration = .milliseconds(800)

    init(items: [NSExtensionItem], finish: @escaping () -> Void) {
        self.items = items
        self.finish = finish
    }

    func load() async {
        guard let snapshot = PlatformSnapshotFile.read(), let api = SharedApi.client(snapshot) else { return state = .signedOut }
        collections = snapshot.collections
        collectionId = collections.first?.id
        guard case .link(let url) = await sharedItem(), let link = await MapLinkService.resolve(url, api: api),
              let coordinates = link.coordinates
        else { return state = .notAPlace }
        state = .place(name: link.name ?? Coordinates.label(coordinates), coordinates: coordinates)
    }

    var canSave: Bool {
        if case .place = state { return collectionId != nil }
        return false
    }

    func save() async {
        guard case .place(let name, let coordinates) = state, let collectionId else { return }
        do {
            try PendingSharesFile.append(PendingShare(name: name, coordinates: coordinates, collectionId: collectionId))
        } catch {
            return
        }
        state = .saved
        try? await Task.sleep(for: Self.savedPause)
        finish()
    }

    func cancel() { finish() }

    private func sharedItem() async -> SharedItem? {
        for provider in items.flatMap({ $0.attachments ?? [] }) {
            if provider.hasItemConformingToTypeIdentifier(UTType.url.identifier),
               let url = try? await provider.loadItem(forTypeIdentifier: UTType.url.identifier) as? URL, url.scheme?.hasPrefix("http") == true {
                return .link(url)
            }
            if provider.hasItemConformingToTypeIdentifier(UTType.vCard.identifier),
               let data = try? await provider.loadItem(forTypeIdentifier: UTType.vCard.identifier) as? Data,
               let text = String(data: data, encoding: .utf8), let item = SharedItem.from(vCard: text) {
                return item
            }
            if provider.hasItemConformingToTypeIdentifier(UTType.plainText.identifier),
               let text = try? await provider.loadItem(forTypeIdentifier: UTType.plainText.identifier) as? String,
               let item = SharedItem.from(text: text) {
                return item
            }
        }
        return nil
    }
}
