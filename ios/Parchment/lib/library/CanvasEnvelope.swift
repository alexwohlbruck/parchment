import Foundation
import ParchmentKit

/// The web's `canvas-envelope.ts` (`hydrateCanvas`), `canvas-body.ts` (`emptyCanvasBody`) and the canvases
/// persistence rule (13a).
nonisolated enum CanvasEnvelope {
    static let emptyBody: [String: JSONValue] = ["layers": .array([]), "annotations": .array([])]

    /// Shareable passes through. Private opens both envelopes; no identity, or either failing, marks it undecryptable.
    static func hydrate(_ canvas: SavedCanvas, seed: Data?, userId: String) -> SavedCanvas {
        var canvas = canvas
        canvas.opened = nil
        canvas.undecryptable = false
        guard canvas.isPrivate else { return canvas }
        guard let seed else {
            canvas.undecryptable = true
            return canvas
        }
        let metadata = canvas.metadataEncrypted.flatMap {
            try? LibraryCrypto.openRecord(.canvasMetadata, envelope: $0, seed: seed, userId: userId, id: canvas.id)
        }
        let body: JSONValue?? = canvas.bodyEncrypted.map {
            try? LibraryCrypto.openRecord(.canvasBody, envelope: $0, seed: seed, userId: userId, id: canvas.id)
        }
        if (canvas.metadataEncrypted != nil && metadata == nil) || body == .some(nil) {
            canvas.undecryptable = true
            return canvas
        }
        canvas.opened = (metadata.map(CanvasMetadata.init(json:)) ?? CanvasMetadata(name: nil), body??.objectValue ?? emptyBody)
        return canvas
    }

    /// As it may be written to disk: a private canvas keeps only its envelopes.
    static func persistable(_ canvas: SavedCanvas) -> SavedCanvas {
        var canvas = canvas
        canvas.opened = nil
        canvas.undecryptable = false
        return canvas
    }

    static func layerCount(_ canvas: SavedCanvas) -> Int { canvas.body["layers"]?.arrayValue?.count ?? 0 }

    static func title(_ canvas: SavedCanvas) -> String {
        canvas.metadata.name?.nilIfEmpty ?? String(localized: "canvases.untitled")
    }

    static func icon(_ canvas: SavedCanvas) -> IconLook {
        if canvas.undecryptable { return IconLook(icon: "Lock", iconPack: .lucide, color: "parchment") }
        return IconLook(icon: canvas.metadata.icon ?? "Map", iconPack: .lucide, color: canvas.metadata.iconColor ?? "iris")
    }
}
