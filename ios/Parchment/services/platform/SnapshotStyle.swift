import Foundation
import os
@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The basemap the map snapshotter draws for extensions and the watch, which can't run the map engine themselves.
@MainActor
enum SnapshotStyle {
    /// The user's basemap in one appearance, written where the snapshotter can read it, with its credit line.
    static func file(dark: Bool, name: String) -> (url: URL, attribution: String)? {
        var variant = MapSettingsStore.shared.variant(dark ? .dark : .light)
        variant.basemap = .standard
        let selection = BasemapSelection(variant: variant, server: ServerStore.shared.selected, projection: .mercator)
        guard let json = BasemapStyleService.shared.style(for: selection, decks: false) else { return nil }
        let url = FileManager.default.temporaryDirectory.appending(path: "\(name)-\(dark ? "dark" : "light").json")
        guard (try? json.write(to: url, atomically: true, encoding: .utf8)) != nil else { return nil }
        return (url, WidgetAttribution.short(styleJSON: json))
    }

    /// Draws without the logo and credit, which the caller places itself, then `render`s over the snapshot on the
    /// main queue, where the snapshotter answers.
    static func take(_ options: MLNMapSnapshotOptions, render: @escaping @MainActor (MLNMapSnapshot) -> UIImage = { $0.image }) async -> UIImage? {
        options.showsLogo = false
        options.showsAttribution = false
        let snapshotter = MLNMapSnapshotter(options: options)
        return await withCheckedContinuation { continuation in
            snapshotter.start { snapshot, error in
                _ = snapshotter
                if let error { Logger(subsystem: "app.parchment", category: "snapshot").error("snapshot failed: \(error.localizedDescription, privacy: .public)") }
                continuation.resume(returning: snapshot.map { snapshot in MainActor.assumeIsolated { render(snapshot) } })
            }
        }
    }
}
